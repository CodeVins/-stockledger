package com.stockledger.domain.stock.strategy;

import com.stockledger.domain.stock.BalanceSnapshot;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 행을 FOR UPDATE로 잠근 뒤 검사·갱신. 같은 품목·창고 요청은 줄을 서서 처리된다. */
@Component
@RequiredArgsConstructor
public class PessimisticLockStrategy implements StockLockStrategy {

    private final JdbcTemplate jdbc;

    @Override
    public LockStrategyType type() {
        return LockStrategyType.PESSIMISTIC;
    }

    @Override
    public BalanceSnapshot apply(Long itemId, Long warehouseId, BigDecimal delta) {
        BalanceSnapshot current = jdbc.queryForObject("""
                SELECT on_hand, allocated FROM stock_balance
                WHERE item_id = ? AND warehouse_id = ?
                FOR UPDATE
                """, (rs, i) -> new BalanceSnapshot(rs.getBigDecimal(1), rs.getBigDecimal(2)), itemId, warehouseId);
        if (current.available().add(delta).signum() < 0) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_STOCK);
        }
        return jdbc.queryForObject("""
                UPDATE stock_balance SET on_hand = on_hand + ?, version = version + 1, updated_at = now()
                WHERE item_id = ? AND warehouse_id = ?
                RETURNING on_hand, allocated
                """, (rs, i) -> new BalanceSnapshot(rs.getBigDecimal(1), rs.getBigDecimal(2)),
                delta, itemId, warehouseId);
    }
}
