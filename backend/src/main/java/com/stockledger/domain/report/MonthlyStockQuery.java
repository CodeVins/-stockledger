package com.stockledger.domain.report;

import com.stockledger.domain.purchase.PurchaseOrderService;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.YearMonth;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 월별 수불부·마감·정합성 검증의 집계 SQL. 모든 쿼리는 store_id로 한정한다. */
@Repository
@RequiredArgsConstructor
public class MonthlyStockQuery {

    private final JdbcTemplate jdbc;

    /** 그달 1일 00:00 KST. 월 구간은 [monthStart(m), monthStart(m + 1)). */
    public static Instant monthStart(YearMonth m) {
        return m.atDay(1).atStartOfDay(PurchaseOrderService.KST).toInstant();
    }

    /** 그달 말 실재고(경계 이전 원장 합계)를 저장한다. 이미 있으면 그대로. 삽입 행 수를 돌려준다. */
    public int closeMonth(Long storeId, YearMonth m) {
        return jdbc.update("""
                INSERT INTO monthly_stock_snapshot(store_id, item_id, warehouse_id, month, closing_qty)
                SELECT store_id, item_id, warehouse_id, ?, SUM(qty) FROM stock_ledger
                WHERE store_id = ? AND occurred_at < ?
                GROUP BY store_id, item_id, warehouse_id
                ON CONFLICT DO NOTHING
                """, Date.valueOf(m.atDay(1)), storeId, Timestamp.from(monthStart(m.plusMonths(1))));
    }
}
