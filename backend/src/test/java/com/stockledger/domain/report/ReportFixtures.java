package com.stockledger.domain.report;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.springframework.jdbc.core.JdbcTemplate;

/** 과거 달 데이터를 만들기 위해 원장에 직접 INSERT한다(원장은 INSERT만 허용). */
public final class ReportFixtures {

    public static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private ReportFixtures() {
    }

    public static Instant kst(int y, int m, int d) {
        return kst(y, m, d, 12, 0);
    }

    public static Instant kst(int y, int m, int d, int hour, int minute) {
        return LocalDateTime.of(y, m, d, hour, minute).atZone(KST).toInstant();
    }

    public static long insertLedger(JdbcTemplate jdbc, long storeId, long memberId, long itemId, long warehouseId,
                             String type, String reason, String qty, Instant occurredAt) {
        return insertLedger(jdbc, storeId, memberId, itemId, warehouseId, type, reason, qty, occurredAt, null);
    }

    public static long insertLedger(JdbcTemplate jdbc, long storeId, long memberId, long itemId, long warehouseId,
                             String type, String reason, String qty, Instant occurredAt, Long reversalOf) {
        return jdbc.queryForObject("""
                INSERT INTO stock_ledger(store_id, item_id, warehouse_id, type, reason, qty, reversal_of,
                                         occurred_at, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, Long.class, storeId, itemId, warehouseId, type, reason, new BigDecimal(qty), reversalOf,
                Timestamp.from(occurredAt), memberId);
    }
}
