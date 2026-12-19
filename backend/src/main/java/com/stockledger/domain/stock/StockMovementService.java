package com.stockledger.domain.stock;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockledger.domain.item.Item;
import com.stockledger.domain.item.ItemRepository;
import com.stockledger.domain.item.ItemService;
import com.stockledger.domain.stock.dto.BatchLine;
import com.stockledger.domain.stock.dto.BatchMovementResponse;
import com.stockledger.domain.stock.dto.DisposalBatchRequest;
import com.stockledger.domain.stock.dto.DisposalRequest;
import com.stockledger.domain.stock.dto.IssueBatchRequest;
import com.stockledger.domain.stock.dto.IssueRequest;
import com.stockledger.domain.stock.dto.MovementResponse;
import com.stockledger.domain.stock.dto.OpeningRequest;
import com.stockledger.domain.stock.dto.ReturnBatchRequest;
import com.stockledger.domain.stock.dto.ReturnRequest;
import com.stockledger.domain.stock.dto.ReverseRequest;
import com.stockledger.domain.warehouse.Warehouse;
import com.stockledger.domain.warehouse.WarehouseService;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import com.stockledger.global.idempotency.IdempotencyService;
import com.stockledger.global.security.LoginMember;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 재고를 바꾸는 업무(초기재고·출고·고객반품·폐기). 각 업무는
 * executor(트랜잭션·재시도) → idempotency(같은 키 1회) → 대상 검증 → StockService.apply 순서로 실행된다.
 */
@Service
@RequiredArgsConstructor
public class StockMovementService {

    private final StockCommandExecutor executor;
    private final IdempotencyService idempotency;
    private final StockService stockService;
    private final StockLedgerRepository ledgerRepository;
    private final ItemService itemService;
    private final ItemRepository itemRepository;
    private final WarehouseService warehouseService;
    private final ObjectMapper objectMapper;

    public MovementResponse opening(LoginMember me, String key, OpeningRequest req) {
        return run(me, key, "/api/stocks/opening", req, () -> {
            assertActiveTarget(me.storeId(), req.itemId(), req.warehouseId());
            // 잠근 뒤 검사: 동시 초기재고·반품과 겹쳐도 "살아 있는 기록이 없을 때만"이 지켜진다
            stockService.lockBalance(me.storeId(), req.itemId(), req.warehouseId());
            if (ledgerRepository.existsLiveEntry(req.itemId(), req.warehouseId())) {
                throw new BusinessException(ErrorCode.OPENING_NOT_ALLOWED);
            }
            return apply(me, req.itemId(), req.warehouseId(), LedgerType.ADJUSTMENT, LedgerReason.OPENING,
                    req.qty(), null, req.memo(), req.expiresOn(), null);
        });
    }

    public MovementResponse issue(LoginMember me, String key, IssueRequest req) {
        return run(me, key, "/api/issues", req, () -> {
            assertActiveTarget(me.storeId(), req.itemId(), req.warehouseId());
            return apply(me, req.itemId(), req.warehouseId(), LedgerType.ISSUE,
                    LedgerReason.valueOf(req.purpose().name()), req.qty().negate(), null, req.memo(), null, req.lotId());
        });
    }

    public MovementResponse returnIn(LoginMember me, String key, ReturnRequest req) {
        return run(me, key, "/api/returns", req, () -> {
            assertActiveTarget(me.storeId(), req.itemId(), req.warehouseId());
            return apply(me, req.itemId(), req.warehouseId(), LedgerType.RETURN_IN, null, req.qty(), null, req.memo(), req.expiresOn(), null);
        });
    }

    public MovementResponse dispose(LoginMember me, String key, DisposalRequest req) {
        return run(me, key, "/api/disposals", req, () -> {
            assertActiveTarget(me.storeId(), req.itemId(), req.warehouseId());
            return apply(me, req.itemId(), req.warehouseId(), LedgerType.DISPOSAL,
                    LedgerReason.valueOf(req.reason().name()), req.qty().negate(), null, req.memo(), null, req.lotId());
        });
    }

    /**
     * 원장 한 행을 되돌린다: 같은 유형·반대 부호·reason=CORRECTION 행을 추가한다.
     * 실수를 바로잡는 것이므로 비활성 품목·창고여도 허용. 한 행은 한 번만(부분 유니크 인덱스로도 보장).
     */
    public MovementResponse reverse(LoginMember me, String key, Long ledgerId, ReverseRequest req) {
        return run(me, key, "/api/ledger/" + ledgerId + "/reverse", req, () -> {
            StockLedger original = ledgerRepository.findByIdAndStoreId(ledgerId, me.storeId())
                    .orElseThrow(() -> new BusinessException(ErrorCode.LEDGER_NOT_FOUND));
            // 발주·이동 문서에서 생긴 행을 되돌리면 문서 수량과 원장이 어긋난다 → 문서(공급처 반품 등)에서 처리
            if (original.getRefType() != null) {
                throw new BusinessException(ErrorCode.REVERSE_NOT_ALLOWED);
            }
            if (original.getReversalOf() != null) {
                throw new BusinessException(ErrorCode.CANNOT_REVERSE_CORRECTION);
            }
            if (ledgerRepository.existsByReversalOf(ledgerId)) {
                throw new BusinessException(ErrorCode.ALREADY_REVERSED);
            }
            return apply(me, original.getItemId(), original.getWarehouseId(), original.getType(),
                    LedgerReason.CORRECTION, original.getQty().negate(), original.getId(), req.memo(), null,
                    original.getLotId());
        });
    }

    public BatchMovementResponse issueBatch(LoginMember me, String key, IssueBatchRequest req) {
        return run(me, key, "/api/issues/batch", req, BatchMovementResponse.class, () ->
                applyBatch(me, req.warehouseId(), req.lines(), LedgerType.ISSUE,
                        LedgerReason.valueOf(req.purpose().name()), -1, req.memo()));
    }

    public BatchMovementResponse disposeBatch(LoginMember me, String key, DisposalBatchRequest req) {
        return run(me, key, "/api/disposals/batch", req, BatchMovementResponse.class, () ->
                applyBatch(me, req.warehouseId(), req.lines(), LedgerType.DISPOSAL,
                        LedgerReason.valueOf(req.reason().name()), -1, req.memo()));
    }

    public BatchMovementResponse returnBatch(LoginMember me, String key, ReturnBatchRequest req) {
        return run(me, key, "/api/returns/batch", req, BatchMovementResponse.class, () ->
                applyBatch(me, req.warehouseId(), req.lines(), LedgerType.RETURN_IN, null, 1, req.memo()));
    }

    /**
     * 여러 품목을 한 트랜잭션에서 처리한다(전부 아니면 전무). 품목은 한 번에 조회해 검증하고,
     * applyAll이 (품목, 창고) 순으로 잠가 교착을 막는다. 가용 부족이면 모자란 품목 이름을 메시지에 담는다.
     */
    private BatchMovementResponse applyBatch(LoginMember me, Long warehouseId, List<BatchLine> lines, LedgerType type,
                                             LedgerReason reason, int sign, String memo) {
        // 같은 품목은 한 줄. 단, 로트를 지정한 줄끼리는 로트가 다르면 같은 품목이어도 된다(지난 로트 여러 개 폐기)
        Set<Long> ids = new LinkedHashSet<>();
        Set<Long> unlotted = new HashSet<>();
        Set<Long> lotIds = new HashSet<>();
        for (BatchLine line : lines) {
            boolean seen = !ids.add(line.itemId());
            boolean dup = line.lotId() == null
                    ? seen || !unlotted.add(line.itemId())
                    : unlotted.contains(line.itemId()) || !lotIds.add(line.lotId());
            if (dup) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, "같은 품목이 두 번 있습니다.");
            }
        }
        Warehouse warehouse = warehouseService.get(me.storeId(), warehouseId);
        Map<Long, Item> items = new HashMap<>();
        for (Item item : itemRepository.findAllByStoreIdAndIdIn(me.storeId(), ids)) {
            items.put(item.getId(), item);
        }
        if (items.size() < ids.size()) {
            throw new BusinessException(ErrorCode.ITEM_NOT_FOUND);
        }
        if (!warehouse.isActive() || items.values().stream().anyMatch(i -> !i.isActive())) {
            throw new BusinessException(ErrorCode.INACTIVE_TARGET);
        }

        String trimmedMemo = memo == null || memo.isBlank() ? null : memo.trim();
        List<StockChange> changes = lines.stream()
                .map(l -> new StockChange(me.storeId(), l.itemId(), warehouseId, type, reason,
                        sign < 0 ? l.qty().negate() : l.qty(), null, me.memberId(), trimmedMemo)
                        .withLot(l.expiresOn(), l.lotId()))
                .toList();
        try {
            return new BatchMovementResponse(stockService.applyAll(changes).stream().map(MovementResponse::from).toList());
        } catch (InsufficientStockException e) {
            throw new BusinessException(e.getErrorCode(),
                    items.get(e.getItemId()).getName() + ": " + e.getErrorCode().getMessage());
        }
    }

    /** 트랜잭션(재시도 포함) 안에서 멱등성 검사 후 업무를 실행한다. */
    MovementResponse run(LoginMember me, String key, String path, Object request, Supplier<MovementResponse> work) {
        return run(me, key, path, request, MovementResponse.class, work);
    }

    <T> T run(LoginMember me, String key, String path, Object request, Class<T> type, Supplier<T> work) {
        String fingerprint = "POST " + path + " " + toJson(request);
        return executor.execute(() -> idempotency.run(me.storeId(), key, fingerprint, type, work));
    }

    MovementResponse apply(LoginMember me, Long itemId, Long warehouseId, LedgerType type, LedgerReason reason,
                           BigDecimal delta, String memo) {
        return apply(me, itemId, warehouseId, type, reason, delta, null, memo);
    }

    MovementResponse apply(LoginMember me, Long itemId, Long warehouseId, LedgerType type, LedgerReason reason,
                           BigDecimal delta, Long reversalOf, String memo) {
        return apply(me, itemId, warehouseId, type, reason, delta, reversalOf, memo, null, null);
    }

    /** expiresOn·lotId는 유통기한 관리 품목의 로트 지정(StockChange 참고). */
    MovementResponse apply(LoginMember me, Long itemId, Long warehouseId, LedgerType type, LedgerReason reason,
                           BigDecimal delta, Long reversalOf, String memo, LocalDate expiresOn, Long lotId) {
        String trimmedMemo = memo == null || memo.isBlank() ? null : memo.trim();
        return MovementResponse.from(stockService.apply(new StockChange(me.storeId(), itemId, warehouseId, type,
                reason, delta, reversalOf, me.memberId(), trimmedMemo).withLot(expiresOn, lotId)));
    }

    /** 품목·창고가 로그인 매장 소속(아니면 404)이고 활성(아니면 409)인지 확인. */
    private void assertActiveTarget(Long storeId, Long itemId, Long warehouseId) {
        Item item = itemService.get(storeId, itemId);
        Warehouse warehouse = warehouseService.get(storeId, warehouseId);
        if (!item.isActive() || !warehouse.isActive()) {
            throw new BusinessException(ErrorCode.INACTIVE_TARGET);
        }
    }

    private String toJson(Object request) {
        try {
            return objectMapper.writeValueAsString(request);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
