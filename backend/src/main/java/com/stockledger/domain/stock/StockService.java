package com.stockledger.domain.stock;

import com.stockledger.domain.stock.strategy.LockStrategyType;
import com.stockledger.domain.stock.strategy.StockLockStrategy;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import com.stockledger.domain.stock.dto.LotPart;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 재고 수량을 바꾸는 유일한 경로. 잔액 갱신(락 전략)과 원장 기록을 같은 트랜잭션에서 한다.
 * 트랜잭션은 호출자(StockCommandExecutor)가 연다 — 낙관적 락 재시도가 트랜잭션 전체를 다시 실행하도록.
 * 대상(품목·창고) 소속·활성 검증은 호출자 책임.
 */
@Service
public class StockService {

    private final StockLockStrategy strategy;
    private final StockLedgerRepository ledgerRepository;
    private final JdbcTemplate jdbc;
    private final LotAllocator lotAllocator;

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    public StockService(List<StockLockStrategy> strategies, @Value("${stock.lock-strategy}") LockStrategyType type,
                        StockLedgerRepository ledgerRepository, JdbcTemplate jdbc, LotAllocator lotAllocator) {
        this.strategy = strategies.stream().filter(s -> s.type() == type).findFirst()
                .orElseThrow(() -> new IllegalStateException("No StockLockStrategy for " + type));
        this.ledgerRepository = ledgerRepository;
        this.jdbc = jdbc;
        this.lotAllocator = lotAllocator;
    }

    public LockStrategyType strategyType() {
        return strategy.type();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public AppliedChange apply(StockChange c) {
        return applyAll(List.of(c)).get(0);
    }

    /**
     * 여러 변경을 한 트랜잭션에서 적용한다. 잔액 행 락을 항상 (item_id, warehouse_id) 오름차순으로 잡도록
     * 안정 정렬한 순서로 적용해, 여러 행을 건드리는 업무(재고 이동)끼리 교착되지 않게 한다.
     * 같은 행의 변경은 입력 순서를 지킨다. 결과는 입력 순서로 돌려준다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<AppliedChange> applyAll(List<StockChange> changes) {
        Integer[] order = new Integer[changes.size()];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        Arrays.sort(order, Comparator.comparing((Integer i) -> changes.get(i).itemId())
                .thenComparing(i -> changes.get(i).warehouseId()));
        AppliedChange[] results = new AppliedChange[changes.size()];
        for (int i : order) {
            results[i] = applyOne(changes.get(i));
        }
        return Arrays.asList(results);
    }

    private AppliedChange applyOne(StockChange c) {
        ensureBalance(c.storeId(), c.itemId(), c.warehouseId());
        BalanceSnapshot balance;
        try {
            balance = strategy.apply(c.itemId(), c.warehouseId(), c.delta());
        } catch (BusinessException e) {
            if (e.getErrorCode() == ErrorCode.INSUFFICIENT_STOCK) {
                throw new InsufficientStockException(c.itemId()); // 여러 품목 업무가 어느 품목인지 알 수 있게
            }
            throw e;
        }
        List<LotPart> lots = applyLots(c, balance);
        if (!c.writesLedger()) {
            return new AppliedChange(List.of(), balance, lots);
        }
        Instant now = Instant.now();
        List<StockLedger> ledgers = lots.isEmpty()
                ? List.of(saveLedger(c, c.delta().onHand(), null, now))
                : lots.stream().map(p -> saveLedger(c, p.qty(), p.lotId(), now)).toList();
        return new AppliedChange(ledgers, balance, lots);
    }

    private StockLedger saveLedger(StockChange c, BigDecimal qty, Long lotId, Instant now) {
        return ledgerRepository.save(new StockLedger(c.storeId(), c.itemId(), c.warehouseId(), c.type(), c.reason(),
                qty, c.reversalOf(), now, c.memberId(), c.memo(), c.refType(), c.refId(), lotId));
    }

    /**
     * 유통기한 관리 품목이면 실재고 증감을 로트에도 반영한다(잔액 행을 잠근 뒤라 lot_tracked 변경과 직렬화된다).
     * 관리 안 하는 품목에 로트 지정이 오면 거절한다(조용히 무시하면 화면 실수를 숨긴다).
     */
    private List<LotPart> applyLots(StockChange c, BalanceSnapshot balance) {
        boolean hasLotInput = c.expiresOn() != null || c.lotId() != null;
        BigDecimal dOnHand = c.delta().onHand();
        // FOR SHARE: 표시를 바꾸는 트랜잭션(품목 행 FOR UPDATE)이 진행 중이면 커밋을 기다려 새 값으로 처리하고,
        // 이 업무가 끝날 때까지 표시 변경을 막는다(그사이 잔액이 생겨 로트 합계가 어긋나지 않게)
        boolean tracked = Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT lot_tracked FROM item WHERE id = ? FOR SHARE", Boolean.class, c.itemId()));
        if (tracked && dOnHand.signum() == 0 && !hasLotInput) {
            // 실재고가 그대로면 로트도 그대로. 이동 요청이 잡는 양은 지나지 않은 로트로 감당돼야 출발할 수 있다
            if (c.delta().allocated().signum() > 0) {
                lotAllocator.assertReservable(c.itemId(), c.warehouseId(), balance.allocated(), LocalDate.now(KST));
            }
            return List.of();
        }
        if (!tracked || dOnHand.signum() == 0) {
            if (hasLotInput) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, "유통기한 관리 품목이 아닙니다.");
            }
            return List.of();
        }
        boolean correction = c.reversalOf() != null;
        if (dOnHand.signum() > 0) {
            if (c.lotId() != null) {
                if (!correction) {
                    throw new BusinessException(ErrorCode.INVALID_INPUT, "들어오는 재고는 로트 대신 유통기한을 지정합니다.");
                }
                return List.of(lotAllocator.addTo(c.itemId(), c.warehouseId(), c.lotId(), dOnHand));
            }
            if (c.expiresOn() == null) {
                throw new BusinessException(ErrorCode.EXPIRY_REQUIRED);
            }
            return List.of(lotAllocator.increase(c.storeId(), c.itemId(), c.warehouseId(), c.expiresOn(), dOnHand));
        }
        boolean issue = c.type() == LedgerType.ISSUE && !correction;
        if (issue && hasLotInput) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "출고는 유통기한 빠른 순으로 자동 처리합니다.");
        }
        if (c.expiresOn() != null) {
            return List.of(lotAllocator.decreaseOn(c.itemId(), c.warehouseId(), c.expiresOn(), dOnHand.negate()));
        }
        // 출고는 이동 요청이 잡아 둔 양을 남긴다. 폐기·공급처 반품·실사는 이미 없어진 물건의 기록이라 막지 않는다
        return lotAllocator.decrease(c.itemId(), c.warehouseId(), c.lotId(), dOnHand.negate(),
                issue || c.type() == LedgerType.TRANSFER_OUT, LocalDate.now(KST),
                issue ? balance.allocated() : BigDecimal.ZERO);
    }

    /**
     * 잔액 행을 만들고(없으면) 트랜잭션 끝까지 잠근다. 같은 품목·창고에 대한 "검사 후 기록" 업무
     * (초기재고: 살아 있는 기록이 없을 때만)를 락 전략과 무관하게 직렬화하기 위해 쓴다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockBalance(Long storeId, Long itemId, Long warehouseId) {
        ensureBalance(storeId, itemId, warehouseId);
        jdbc.queryForObject("SELECT 1 FROM stock_balance WHERE item_id = ? AND warehouse_id = ? FOR UPDATE",
                Integer.class, itemId, warehouseId);
    }

    /** 수량 0인 잔액 행을 만든다(이미 있으면 그대로). 동시에 호출돼도 PK 충돌 없음. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void ensureBalance(Long storeId, Long itemId, Long warehouseId) {
        jdbc.update("""
                INSERT INTO stock_balance(item_id, warehouse_id, store_id) VALUES (?, ?, ?)
                ON CONFLICT (item_id, warehouse_id) DO NOTHING
                """, itemId, warehouseId, storeId);
    }
}
