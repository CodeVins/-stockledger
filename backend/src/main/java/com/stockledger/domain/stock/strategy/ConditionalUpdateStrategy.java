package com.stockledger.domain.stock.strategy;

import com.stockledger.domain.stock.BalanceSnapshot;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 검사와 갱신을 UPDATE 한 문장으로. 영향 행이 없으면 재고 부족. 행 락은 UPDATE 동안만 잡힌다. */
@Component
@RequiredArgsConstructor
public class ConditionalUpdateStrategy implements StockLockStrategy {

    private final JdbcTemplate jdbc;

    @Override
    public LockStrategyType type() {
        return LockStrategyType.CONDITIONAL;
    }

    @Override
    public BalanceSnapshot apply(Long itemId, Long warehouseId, BigDecimal delta) {
        List<BalanceSnapshot> updated = jdbc.query("""
                UPDATE stock_balance SET on_hand = on_hand + ?, version = version + 1, updated_at = now()
                WHERE item_id = ? AND warehouse_id = ? AND on_hand + ? - allocated >= 0
                RETURNING on_hand, allocated
                """, (rs, i) -> new BalanceSnapshot(rs.getBigDecimal(1), rs.getBigDecimal(2)),
                delta, itemId, warehouseId, delta);
        if (updated.isEmpty()) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_STOCK);
        }
        return updated.get(0);
    }
}
