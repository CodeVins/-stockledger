package com.stockledger.domain.stock.strategy;

import com.stockledger.domain.stock.BalanceSnapshot;
import org.springframework.jdbc.core.RowMapper;

/** 세 전략이 공유하는 UPDATE 절과 RETURNING 매핑. */
final class BalanceSql {

    static final String SET = "on_hand = on_hand + ?, allocated = allocated + ?, in_transit = in_transit + ?, "
            + "version = version + 1, updated_at = now()";
    static final String RETURNING = "RETURNING on_hand, allocated, in_transit";
    static final RowMapper<BalanceSnapshot> SNAPSHOT = (rs, i) ->
            new BalanceSnapshot(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3));

    private BalanceSql() {
    }
}
