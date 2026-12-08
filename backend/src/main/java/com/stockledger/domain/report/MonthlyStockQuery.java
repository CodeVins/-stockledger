package com.stockledger.domain.report;

import com.stockledger.domain.purchase.PurchaseOrderService;
import com.stockledger.domain.stock.LedgerType;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 월별 수불부·마감·정합성 검증의 집계 SQL. 모든 쿼리는 store_id로 한정한다. */
@Repository
@RequiredArgsConstructor
public class MonthlyStockQuery {

    /** (품목, 창고) 키. */
    public record Key(Long itemId, Long warehouseId) {
    }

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

    public boolean hasSnapshot(Long storeId, YearMonth m) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM monthly_stock_snapshot WHERE store_id = ? AND month = ?)",
                Boolean.class, storeId, Date.valueOf(m.atDay(1))));
    }

    public Map<Key, BigDecimal> openingFromSnapshot(Long storeId, YearMonth prev, Long warehouseId) {
        return sums("""
                SELECT item_id, warehouse_id, closing_qty FROM monthly_stock_snapshot
                WHERE store_id = ? AND month = ?""", warehouseId, storeId, Date.valueOf(prev.atDay(1)));
    }

    public Map<Key, BigDecimal> openingFromLedger(Long storeId, Instant start, Long warehouseId) {
        return sums("""
                SELECT item_id, warehouse_id, SUM(qty) FROM stock_ledger
                WHERE store_id = ? AND occurred_at < ?""", warehouseId, storeId, Timestamp.from(start));
    }

    /** 그달 원장을 (품목, 창고, 유형)별 순합계로. 정정 행은 원래 유형으로 쌓이므로 자동 상계된다. */
    public Map<Key, Map<LedgerType, BigDecimal>> monthSums(Long storeId, Instant start, Instant end,
                                                           Long warehouseId) {
        List<Object> args = new ArrayList<>(List.of(storeId, Timestamp.from(start), Timestamp.from(end)));
        String sql = "SELECT item_id, warehouse_id, type, SUM(qty) FROM stock_ledger"
                + " WHERE store_id = ? AND occurred_at >= ? AND occurred_at < ?"
                + warehouseFilter("warehouse_id", warehouseId, args) + " GROUP BY item_id, warehouse_id, type";
        Map<Key, Map<LedgerType, BigDecimal>> result = new HashMap<>();
        jdbc.query(sql, rs -> {
            result.computeIfAbsent(new Key(rs.getLong(1), rs.getLong(2)), k -> new EnumMap<>(LedgerType.class))
                    .put(LedgerType.valueOf(rs.getString(3)), rs.getBigDecimal(4));
        }, args.toArray());
        return result;
    }

    /** boundary 시점에 도착 창고로 오는 중인 이동 수량(출발했고, 아직 도착하지 않음). */
    public Map<Key, BigDecimal> inTransitAt(Long storeId, Instant boundary, Long warehouseId) {
        Timestamp at = Timestamp.from(boundary);
        List<Object> args = new ArrayList<>(List.of(storeId, at, at));
        String sql = """
                SELECT l.item_id, t.to_warehouse_id, SUM(l.qty) FROM transfer t
                JOIN transfer_line l ON l.transfer_id = t.id
                WHERE t.store_id = ? AND t.shipped_at < ? AND (t.received_at IS NULL OR t.received_at >= ?)"""
                + warehouseFilter("t.to_warehouse_id", warehouseId, args) + " GROUP BY l.item_id, t.to_warehouse_id";
        return collect(sql, args);
    }

    private Map<Key, BigDecimal> sums(String selectWhere, Long warehouseId, Object... baseArgs) {
        List<Object> args = new ArrayList<>(List.of(baseArgs));
        String sql = selectWhere + warehouseFilter("warehouse_id", warehouseId, args)
                + (selectWhere.contains("SUM(") ? " GROUP BY item_id, warehouse_id" : "");
        return collect(sql, args);
    }

    private Map<Key, BigDecimal> collect(String sql, List<Object> args) {
        Map<Key, BigDecimal> result = new HashMap<>();
        jdbc.query(sql, rs -> {
            result.put(new Key(rs.getLong(1), rs.getLong(2)), rs.getBigDecimal(3));
        }, args.toArray());
        return result;
    }

    private static String warehouseFilter(String column, Long warehouseId, List<Object> args) {
        if (warehouseId == null) {
            return "";
        }
        args.add(warehouseId);
        return " AND " + column + " = ?";
    }
}
