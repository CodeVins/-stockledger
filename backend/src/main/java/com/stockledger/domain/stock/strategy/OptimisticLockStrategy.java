package com.stockledger.domain.stock.strategy;

import com.stockledger.domain.stock.BalanceDelta;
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

    private record Versioned(BigDecimal available, long version) {
    }

    @Override
    public LockStrategyType type() {
        return LockStrategyType.OPTIMISTIC;
    }

    @Override
    public BalanceSnapshot apply(Long itemId, Long warehouseId, BalanceDelta delta) {
        Versioned current = jdbc.queryForObject("""
                SELECT on_hand - allocated, version FROM stock_balance
                WHERE item_id = ? AND warehouse_id = ?
                """, (rs, i) -> new Versioned(rs.getBigDecimal(1), rs.getLong(2)), itemId, warehouseId);
        if (current.available().add(delta.availableChange()).signum() < 0) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_STOCK);
        }
        List<BalanceSnapshot> updated = jdbc.query("UPDATE stock_balance SET " + BalanceSql.SET
                        + " WHERE item_id = ? AND warehouse_id = ? AND version = ? " + BalanceSql.RETURNING,
                BalanceSql.SNAPSHOT, delta.onHand(), delta.allocated(), delta.inTransit(), itemId, warehouseId,
                current.version());
        if (updated.isEmpty()) {
            throw new OptimisticConflictException();
        }
        return updated.get(0);
    }
}
