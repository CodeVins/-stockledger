package com.stockledger.domain.stock.strategy;

import com.stockledger.domain.stock.BalanceSnapshot;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 락 없이 읽고, version이 그대로일 때만 갱신. 바뀌었으면 OptimisticConflictException → 재시도. */
@Component
@RequiredArgsConstructor
public class OptimisticLockStrategy implements StockLockStrategy {

    private final JdbcTemplate jdbc;

    private record Versioned(BigDecimal onHand, BigDecimal allocated, long version) {
    }

    @Override
    public LockStrategyType type() {
        return LockStrategyType.OPTIMISTIC;
    }

    @Override
    public BalanceSnapshot apply(Long itemId, Long warehouseId, BigDecimal delta) {
        Versioned current = jdbc.queryForObject("""
                SELECT on_hand, allocated, version FROM stock_balance
                WHERE item_id = ? AND warehouse_id = ?
                """, (rs, i) -> new Versioned(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getLong(3)),
                itemId, warehouseId);
        if (current.onHand().subtract(current.allocated()).add(delta).signum() < 0) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_STOCK);
        }
        List<BalanceSnapshot> updated = jdbc.query("""
                UPDATE stock_balance SET on_hand = on_hand + ?, version = version + 1, updated_at = now()
                WHERE item_id = ? AND warehouse_id = ? AND version = ?
                RETURNING on_hand, allocated
                """, (rs, i) -> new BalanceSnapshot(rs.getBigDecimal(1), rs.getBigDecimal(2)),
                delta, itemId, warehouseId, current.version());
        if (updated.isEmpty()) {
            throw new OptimisticConflictException();
        }
        return updated.get(0);
    }
}
