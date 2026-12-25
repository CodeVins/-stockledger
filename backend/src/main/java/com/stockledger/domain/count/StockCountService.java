package com.stockledger.domain.count;

import com.stockledger.domain.count.dto.StockCountCreateRequest;
import com.stockledger.domain.count.dto.StockCountDetail;
import com.stockledger.domain.count.dto.StockCountSummary;
import com.stockledger.domain.item.Item;
import com.stockledger.domain.item.ItemRepository;
import com.stockledger.domain.item.ItemService;
import com.stockledger.domain.member.Member;
import com.stockledger.domain.member.MemberRepository;
import com.stockledger.domain.stock.LedgerReason;
import com.stockledger.domain.stock.LedgerType;
import com.stockledger.domain.stock.StockBalance;
import com.stockledger.domain.stock.StockBalanceId;
import com.stockledger.domain.stock.StockBalanceRepository;
import com.stockledger.domain.stock.StockChange;
import com.stockledger.domain.stock.StockCommandExecutor;
import com.stockledger.domain.stock.StockService;
import com.stockledger.domain.warehouse.Warehouse;
import com.stockledger.domain.warehouse.WarehouseService;
import com.stockledger.global.common.PageResponse;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import com.stockledger.global.idempotency.IdempotencyService;
import com.stockledger.global.security.LoginMember;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 재고 실사. 줄 입력은 그 순간의 실재고를 book으로 함께 저장하고, 확정은 줄마다 (센 수량 − book)만큼만
 * 실재고를 더한다 — 세는 동안 생긴 출고·입고를 지우지 않기 위해서. 확정 원장은 ADJUSTMENT/COUNT,
 * ref_type=STOCK_COUNT → 정정 API로 되돌릴 수 없다.
 */
@Service
@RequiredArgsConstructor
public class StockCountService {

    static final String REF_STOCK_COUNT = "STOCK_COUNT";

    private final StockCommandExecutor executor;
    private final IdempotencyService idempotency;
    private final StockService stockService;
    private final StockCountRepository countRepository;
    private final StockBalanceRepository balanceRepository;
    private final WarehouseService warehouseService;
    private final ItemService itemService;
    private final ItemRepository itemRepository;
    private final MemberRepository memberRepository;

    @Transactional
    public StockCountDetail create(LoginMember me, StockCountCreateRequest req) {
        Warehouse w = warehouseService.get(me.storeId(), req.warehouseId());
        if (!w.isActive()) {
            throw new BusinessException(ErrorCode.INACTIVE_TARGET);
        }
        if (countRepository.existsByWarehouseIdAndStatus(w.getId(), StockCountStatus.OPEN)) {
            throw new BusinessException(ErrorCode.COUNT_ALREADY_OPEN);
        }
        String memo = req.memo() == null || req.memo().isBlank() ? null : req.memo().trim();
        try {
            return toDetail(countRepository.saveAndFlush(StockCount.open(me.storeId(), w.getId(), me.memberId(), memo)));
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.COUNT_ALREADY_OPEN); // 동시에 시작한 경우(부분 유니크)
        }
    }

    @Transactional
    public StockCountDetail putLine(LoginMember me, Long id, Long itemId, BigDecimal countedQty) {
        StockCount c = countRepository.findForLineByIdAndStoreId(id, me.storeId())
                .orElseThrow(() -> new BusinessException(ErrorCode.STOCK_COUNT_NOT_FOUND));
        Item item = itemService.get(me.storeId(), itemId);
        if (!item.isActive()) {
            throw new BusinessException(ErrorCode.INACTIVE_TARGET);
        }
        if (item.isLotTracked()) { // 로트 실사는 2단계
            throw new BusinessException(ErrorCode.LOT_NOT_SUPPORTED);
        }
        BigDecimal book = balanceRepository.findById(new StockBalanceId(itemId, c.getWarehouseId()))
                .map(StockBalance::getOnHand).orElse(BigDecimal.ZERO);
        c.putLine(itemId, countedQty, book, me.memberId(), Instant.now());
        countRepository.flush();
        return toDetail(c);
    }

    @Transactional
    public StockCountDetail deleteLine(LoginMember me, Long id, Long itemId) {
        StockCount c = countRepository.findForLineByIdAndStoreId(id, me.storeId())
                .orElseThrow(() -> new BusinessException(ErrorCode.STOCK_COUNT_NOT_FOUND));
        c.removeLine(itemId);
        countRepository.flush();
        return toDetail(c);
    }

    /** 확정(OPEN만): 차이가 있는 줄만 실재고 ± 차이 + 원장. 가용이 모자라면 전부 롤백(409 INSUFFICIENT_STOCK). */
    public StockCountDetail complete(LoginMember me, String key, Long id) {
        String fingerprint = "POST /api/stock-counts/" + id + "/complete";
        return executor.execute(() -> idempotency.run(me.storeId(), key, fingerprint, StockCountDetail.class, () -> {
            StockCount c = lockForUpdate(me.storeId(), id);
            // 표시를 켜기 전에 입력된 줄: 로트 없이 조정하면 로트 합계가 깨진다(로트 실사는 2단계)
            List<Long> diffItems = c.getLines().stream().filter(l -> l.getDiff().signum() != 0)
                    .map(StockCountLine::getItemId).toList();
            if (!diffItems.isEmpty() && itemRepository.findAllByStoreIdAndIdIn(me.storeId(), diffItems).stream()
                    .anyMatch(Item::isLotTracked)) {
                throw new BusinessException(ErrorCode.LOT_NOT_SUPPORTED);
            }
            c.complete(me.memberId(), Instant.now());
            countRepository.flush();
            List<StockChange> changes = c.getLines().stream()
                    .filter(l -> l.getDiff().signum() != 0)
                    .map(l -> new StockChange(me.storeId(), l.getItemId(), c.getWarehouseId(), LedgerType.ADJUSTMENT,
                            LedgerReason.COUNT, l.getDiff(), null, me.memberId(), "실사 #" + c.getId(),
                            REF_STOCK_COUNT, c.getId()))
                    .toList();
            if (!changes.isEmpty()) {
                stockService.applyAll(changes);
            }
            return toDetail(c);
        }));
    }

    @Transactional
    public StockCountDetail cancel(LoginMember me, Long id) {
        StockCount c = lockForUpdate(me.storeId(), id);
        c.cancel(me.memberId(), Instant.now());
        countRepository.flush();
        return toDetail(c);
    }

    @Transactional(readOnly = true)
    public StockCountDetail detail(Long storeId, Long id) {
        return toDetail(countRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.STOCK_COUNT_NOT_FOUND)));
    }

    @Transactional(readOnly = true)
    public PageResponse<StockCountSummary> search(Long storeId, Long warehouseId, StockCountStatus status,
                                                  Pageable pageable) {
        return PageResponse.from(countRepository.search(storeId, warehouseId, status, pageable));
    }

    private StockCount lockForUpdate(Long storeId, Long id) {
        return countRepository.findForUpdateByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.STOCK_COUNT_NOT_FOUND));
    }

    private StockCountDetail toDetail(StockCount c) {
        Warehouse w = warehouseService.get(c.getStoreId(), c.getWarehouseId());
        Map<Long, Item> items = itemRepository.findAllById(c.getLines().stream().map(StockCountLine::getItemId).toList())
                .stream().collect(Collectors.toMap(Item::getId, Function.identity()));
        Set<Long> memberIds = new HashSet<>();
        memberIds.add(c.getCreatedBy());
        if (c.getCompletedBy() != null) {
            memberIds.add(c.getCompletedBy());
        }
        c.getLines().forEach(l -> memberIds.add(l.getCountedBy()));
        Map<Long, String> names = memberRepository.findAllById(memberIds).stream()
                .collect(Collectors.toMap(Member::getId, Member::getName));
        List<StockCountDetail.Line> lines = c.getLines().stream().map(l -> {
            Item item = items.get(l.getItemId());
            return new StockCountDetail.Line(l.getItemId(), item.getSku(), item.getName(), item.getUnit(),
                    l.getCountedQty(), l.getBookQty(), l.getDiff(), names.get(l.getCountedBy()), l.getCountedAt(),
                    item.getPackName(), item.getPackSize());
        }).toList();
        return new StockCountDetail(c.getId(), c.getStatus(), w.getId(), w.getName(), c.getMemo(), c.getCreatedAt(),
                names.get(c.getCreatedBy()), c.getCompletedAt(), names.get(c.getCompletedBy()), c.getVersion(), lines);
    }
}
