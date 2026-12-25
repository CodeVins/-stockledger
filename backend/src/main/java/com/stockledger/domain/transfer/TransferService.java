package com.stockledger.domain.transfer;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockledger.domain.item.Item;
import com.stockledger.domain.item.ItemRepository;
import com.stockledger.domain.item.ItemService;
import com.stockledger.domain.member.Member;
import com.stockledger.domain.member.MemberRepository;
import com.stockledger.domain.stock.AppliedChange;
import com.stockledger.domain.stock.BalanceDelta;
import com.stockledger.domain.stock.LedgerReason;
import com.stockledger.domain.stock.LedgerType;
import com.stockledger.domain.stock.StockChange;
import com.stockledger.domain.stock.StockCommandExecutor;
import com.stockledger.domain.stock.StockService;
import com.stockledger.domain.transfer.dto.TransferCreateRequest;
import com.stockledger.domain.transfer.dto.TransferDetail;
import com.stockledger.domain.transfer.dto.TransferLineRequest;
import com.stockledger.domain.transfer.dto.TransferReceiveLineRequest;
import com.stockledger.domain.transfer.dto.TransferReceiveRequest;
import com.stockledger.domain.transfer.dto.TransferSearchCondition;
import com.stockledger.domain.transfer.dto.TransferSummary;
import com.stockledger.domain.warehouse.Warehouse;
import com.stockledger.domain.warehouse.WarehouseService;
import com.stockledger.global.common.PageResponse;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import com.stockledger.global.idempotency.IdempotencyService;
import com.stockledger.global.security.LoginMember;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 재고 이동. 재고를 바꾸는 동작(요청·출발·도착·취소)은 2단계 경로를 탄다:
 * executor(트랜잭션) → idempotency(같은 키 1회) → 이동 문서 전이 → StockService.applyAll.
 * 이동 원장은 ref_type=TRANSFER, ref_id=이동 id → 정정 API로 되돌릴 수 없다.
 */
@Service
@RequiredArgsConstructor
public class TransferService {

    static final String REF_TRANSFER = "TRANSFER";

    private final StockCommandExecutor executor;
    private final IdempotencyService idempotency;
    private final StockService stockService;
    private final TransferRepository transferRepository;
    private final WarehouseService warehouseService;
    private final ItemService itemService;
    private final ItemRepository itemRepository;
    private final MemberRepository memberRepository;
    private final ObjectMapper objectMapper;

    /** 요청: 줄마다 출발 창고 할당 +qty(가용 부족 409 INSUFFICIENT_STOCK). 원장 없음. */
    public TransferDetail request(LoginMember me, String key, TransferCreateRequest req) {
        return run(me, key, "/api/transfers", req, () -> {
            if (req.fromWarehouseId().equals(req.toWarehouseId())) {
                throw new BusinessException(ErrorCode.SAME_WAREHOUSE_TRANSFER);
            }
            Warehouse from = warehouseService.get(me.storeId(), req.fromWarehouseId());
            Warehouse to = warehouseService.get(me.storeId(), req.toWarehouseId());
            if (!from.isActive() || !to.isActive()) {
                throw new BusinessException(ErrorCode.INACTIVE_TARGET);
            }
            assertActiveItems(me.storeId(), req.lines());
            Transfer t = Transfer.request(me.storeId(), from.getId(), to.getId(), me.memberId(), Instant.now(),
                    trimToNull(req.memo()));
            req.lines().forEach(l -> t.addLine(l.itemId(), l.qty()));
            transferRepository.save(t);
            stockService.applyAll(t.getLines().stream()
                    .map(l -> balanceOnly(me, l.getItemId(), t.getFromWarehouseId(), BalanceDelta.allocated(l.getQty())))
                    .toList());
            return flushedDetail(t);
        });
    }

    /**
     * 출발(REQUESTED만): 줄마다 출발 창고 실재고 −qty·할당 −qty + 원장 TRANSFER_OUT, 도착 창고 이동중 +qty(원장 없음).
     * 유통기한 관리 품목은 지나지 않은 로트를 빠른 순으로 싣고, 나뉜 날짜를 줄에 남긴다.
     * 요청 뒤 비활성이 된 품목·창고도 허용(이미 확보된 물건).
     */
    public TransferDetail ship(LoginMember me, String key, Long id) {
        return run(me, key, "/api/transfers/" + id + "/ship", null, () -> {
            Transfer t = get(me.storeId(), id);
            t.ship(me.memberId(), Instant.now());
            lockDocument();
            List<StockChange> changes = new ArrayList<>();
            for (TransferLine l : t.getLines()) {
                BigDecimal q = l.getQty();
                changes.add(new StockChange(me.storeId(), l.getItemId(), t.getFromWarehouseId(),
                        LedgerType.TRANSFER_OUT, null, new BalanceDelta(q.negate(), q.negate(), BigDecimal.ZERO),
                        null, me.memberId(), t.getMemo(), REF_TRANSFER, t.getId()));
                changes.add(balanceOnly(me, l.getItemId(), t.getToWarehouseId(), BalanceDelta.inTransit(q)));
            }
            List<AppliedChange> applied = stockService.applyAll(changes);
            for (int i = 0; i < t.getLines().size(); i++) { // 줄마다 변경 두 개(출발·도착 창고) 중 앞의 것
                TransferLine line = t.getLines().get(i);
                applied.get(2 * i).lots().forEach(p -> line.addLot(p.expiresOn(), p.qty().negate()));
            }
            return flushedDetail(t);
        });
    }

    /**
     * 도착(SHIPPED만): 줄마다 도착 창고 실재고 +qty·이동중 −qty + 원장 TRANSFER_IN(+보낸 수량),
     * 손실이 있으면 이어서 실재고 −손실 + 원장 ADJUSTMENT/TRANSIT_LOSS. 원장만 봐도 "보냄 → 받음 → 잃음"이 이어진다.
     */
    public TransferDetail receive(LoginMember me, String key, Long id, TransferReceiveRequest req) {
        return run(me, key, "/api/transfers/" + id + "/receive", req, () -> {
            Map<Long, BigDecimal> received = new HashMap<>();
            Map<Long, Map<LocalDate, BigDecimal>> receivedLots = new HashMap<>();
            for (TransferReceiveLineRequest r : req.lines()) {
                BigDecimal before = r.expiresOn() == null ? received.put(r.lineId(), r.receivedQty())
                        : receivedLots.computeIfAbsent(r.lineId(), k -> new HashMap<>())
                                .put(r.expiresOn(), r.receivedQty());
                if (before != null) {
                    throw new BusinessException(ErrorCode.INVALID_INPUT);
                }
            }
            Transfer t = get(me.storeId(), id);
            t.receive(me.memberId(), Instant.now(), received, receivedLots);
            lockDocument();
            String memo = trimToNull(req.memo());
            List<StockChange> changes = new ArrayList<>();
            for (TransferLine l : t.getLines()) {
                if (l.getLots().isEmpty()) {
                    addArrival(changes, me, t, l.getItemId(), l.getQty(), l.getLostQty(), memo, null);
                }
                l.getLots().forEach(lot -> addArrival(changes, me, t, l.getItemId(), lot.getQty(), lot.getLostQty(),
                        memo, lot.getExpiresOn()));
            }
            stockService.applyAll(changes);
            return flushedDetail(t);
        });
    }

    private static void addArrival(List<StockChange> changes, LoginMember me, Transfer t, Long itemId, BigDecimal qty,
                                   BigDecimal lost, String memo, LocalDate expiresOn) {
        changes.add(new StockChange(me.storeId(), itemId, t.getToWarehouseId(), LedgerType.TRANSFER_IN, null,
                new BalanceDelta(qty, BigDecimal.ZERO, qty.negate()), null, me.memberId(), memo, REF_TRANSFER,
                t.getId()).withLot(expiresOn, null));
        if (lost.signum() > 0) {
            changes.add(new StockChange(me.storeId(), itemId, t.getToWarehouseId(), LedgerType.ADJUSTMENT,
                    LedgerReason.TRANSIT_LOSS, lost.negate(), null, me.memberId(), memo, REF_TRANSFER, t.getId())
                    .withLot(expiresOn, null));
        }
    }

    /** 취소(REQUESTED만): 줄마다 출발 창고 할당 −qty. 원장 없음. */
    public TransferDetail cancel(LoginMember me, String key, Long id) {
        return run(me, key, "/api/transfers/" + id + "/cancel", null, () -> {
            Transfer t = get(me.storeId(), id);
            t.cancel(me.memberId(), Instant.now());
            lockDocument();
            stockService.applyAll(t.getLines().stream()
                    .map(l -> balanceOnly(me, l.getItemId(), t.getFromWarehouseId(),
                            BalanceDelta.allocated(l.getQty().negate())))
                    .toList());
            return flushedDetail(t);
        });
    }

    @Transactional(readOnly = true)
    public TransferDetail detail(Long storeId, Long id) {
        return toDetail(get(storeId, id));
    }

    @Transactional(readOnly = true)
    public PageResponse<TransferSummary> search(Long storeId, TransferSearchCondition cond, Pageable pageable) {
        return PageResponse.from(transferRepository.search(storeId, cond, pageable));
    }

    /** 매장 소속 이동(아니면 404). */
    public Transfer get(Long storeId, Long id) {
        return transferRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.TRANSFER_NOT_FOUND));
    }

    /** 트랜잭션(재시도 포함) 안에서 멱등성 검사 후 작업을 실행한다. */
    TransferDetail run(LoginMember me, String key, String path, Object request, Supplier<TransferDetail> work) {
        String fingerprint = "POST " + path + " " + toJson(request);
        return executor.execute(() -> idempotency.run(me.storeId(), key, fingerprint, TransferDetail.class, work));
    }

    /** 원장 없이 할당·이동중만 바꾸는 변경. */
    static StockChange balanceOnly(LoginMember me, Long itemId, Long warehouseId, BalanceDelta delta) {
        return new StockChange(me.storeId(), itemId, warehouseId, null, null, delta, null, me.memberId(), null,
                null, null);
    }

    /**
     * 상태 전이(version 증가)를 잔액보다 먼저 DB에 반영한다. 같은 이동을 다른 키로 동시에 처리하면 늦은 쪽은
     * 이동 행의 UPDATE에서 기다렸다가 version 불일치로 실패한다(409 TRANSFER_CONFLICT) — 잔액을 건드리기 전에.
     */
    private void lockDocument() {
        transferRepository.flush();
    }

    TransferDetail flushedDetail(Transfer t) {
        transferRepository.flush();
        return toDetail(t);
    }

    private TransferDetail toDetail(Transfer t) {
        Warehouse from = warehouseService.get(t.getStoreId(), t.getFromWarehouseId());
        Warehouse to = warehouseService.get(t.getStoreId(), t.getToWarehouseId());
        Map<Long, Item> items = itemRepository.findAllById(t.getLines().stream().map(TransferLine::getItemId).toList())
                .stream().collect(Collectors.toMap(Item::getId, Function.identity()));
        Map<Long, String> names = memberRepository.findAllById(Stream.of(t.getRequestedBy(), t.getShippedBy(),
                        t.getReceivedBy(), t.getCanceledBy()).filter(Objects::nonNull).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Member::getId, Member::getName));
        List<TransferDetail.Line> lines = t.getLines().stream().map(l -> {
            Item item = items.get(l.getItemId());
            return new TransferDetail.Line(l.getId(), l.getItemId(), item.getSku(), item.getName(), l.getQty(),
                    l.getReceivedQty(), l.getLostQty(), item.getUnit(), item.isLotTracked(),
                    l.getLots().stream().map(x -> new TransferDetail.Lot(x.getExpiresOn(), x.getQty(),
                            x.getReceivedQty(), x.getLostQty())).toList());
        }).toList();
        return new TransferDetail(t.getId(), t.getStatus(), from.getId(), from.getName(), to.getId(), to.getName(),
                t.getMemo(), t.getRequestedAt(), names.get(t.getRequestedBy()), t.getShippedAt(),
                names.get(t.getShippedBy()), t.getReceivedAt(), names.get(t.getReceivedBy()), t.getCanceledAt(),
                names.get(t.getCanceledBy()), t.getVersion(), lines);
    }

    /** 같은 품목 중복은 400, 다른 매장 품목은 404, 비활성 품목은 409. */
    private void assertActiveItems(Long storeId, List<TransferLineRequest> lines) {
        Set<Long> seen = new HashSet<>();
        for (TransferLineRequest l : lines) {
            if (!seen.add(l.itemId())) {
                throw new BusinessException(ErrorCode.INVALID_INPUT);
            }
        }
        for (TransferLineRequest l : lines) {
            Item item = itemService.get(storeId, l.itemId());
            if (!item.isActive()) {
                throw new BusinessException(ErrorCode.INACTIVE_TARGET);
            }
        }
    }

    private String toJson(Object request) {
        try {
            return objectMapper.writeValueAsString(request);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String trimToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
