package com.stockledger.domain.stock;

import com.stockledger.domain.stock.strategy.LockStrategyType;
import com.stockledger.domain.stock.strategy.StockLockStrategy;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import java.time.Instant;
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

    public StockService(List<StockLockStrategy> strategies, @Value("${stock.lock-strategy}") LockStrategyType type,
                        StockLedgerRepository ledgerRepository, JdbcTemplate jdbc) {
        this.strategy = strategies.stream().filter(s -> s.type() == type).findFirst()
                .orElseThrow(() -> new IllegalStateException("No StockLockStrategy for " + type));
        this.ledgerRepository = ledgerRepository;
        this.jdbc = jdbc;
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
        StockLedger ledger = c.writesLedger()
                ? ledgerRepository.save(new StockLedger(c.storeId(), c.itemId(), c.warehouseId(), c.type(),
                        c.reason(), c.delta().onHand(), c.reversalOf(), Instant.now(), c.memberId(), c.memo(),
                        c.refType(), c.refId(), null))
                : null;
        return new AppliedChange(ledger, balance);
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
