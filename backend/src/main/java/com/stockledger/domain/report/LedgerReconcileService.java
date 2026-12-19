package com.stockledger.domain.report;

import com.stockledger.domain.report.dto.LedgerMismatch;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 정합성 검증: (품목, 창고)별 원장 합계 = 잔액 on_hand 인지. 정상이면 항상 빈 목록(같은 트랜잭션 구조). */
@Service
@RequiredArgsConstructor
public class LedgerReconcileService {

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public List<LedgerMismatch> mismatches(Long storeId) {
        List<LedgerMismatch> found = new ArrayList<>(balanceMismatches(storeId));
        // 유통기한 관리 품목: 로트 합 = 잔액 on_hand
        found.addAll(jdbc.query("""
                SELECT b.item_id, b.warehouse_id, COALESCE(s.total, 0), b.on_hand
                FROM stock_balance b
                JOIN item i ON i.id = b.item_id AND i.lot_tracked
                LEFT JOIN (SELECT item_id, warehouse_id, SUM(on_hand) AS total FROM stock_lot
                           WHERE store_id = ? GROUP BY item_id, warehouse_id) s
                  ON s.item_id = b.item_id AND s.warehouse_id = b.warehouse_id
                WHERE b.store_id = ? AND b.on_hand <> COALESCE(s.total, 0)
                ORDER BY 1, 2
                """, (rs, i) -> new LedgerMismatch(rs.getLong(1), rs.getLong(2), rs.getBigDecimal(3),
                rs.getBigDecimal(4), "LOT_SUM"), storeId, storeId));
        // 로트마다 원장(lot_id) 합 = 로트 on_hand
        found.addAll(jdbc.query("""
                SELECT t.item_id, t.warehouse_id, COALESCE(l.total, 0), t.on_hand
                FROM stock_lot t
                LEFT JOIN (SELECT lot_id, SUM(qty) AS total FROM stock_ledger
                           WHERE store_id = ? AND lot_id IS NOT NULL GROUP BY lot_id) l ON l.lot_id = t.id
                WHERE t.store_id = ? AND t.on_hand <> COALESCE(l.total, 0)
                ORDER BY 1, 2
                """, (rs, i) -> new LedgerMismatch(rs.getLong(1), rs.getLong(2), rs.getBigDecimal(3),
                rs.getBigDecimal(4), "LOT_LEDGER"), storeId, storeId));
        return found;
    }

    private List<LedgerMismatch> balanceMismatches(Long storeId) {
        return jdbc.query("""
                SELECT COALESCE(b.item_id, l.item_id), COALESCE(b.warehouse_id, l.warehouse_id),
                       COALESCE(l.total, 0), COALESCE(b.on_hand, 0)
                FROM (SELECT item_id, warehouse_id, on_hand FROM stock_balance WHERE store_id = ?) b
                FULL OUTER JOIN (SELECT item_id, warehouse_id, SUM(qty) AS total FROM stock_ledger
                                 WHERE store_id = ? GROUP BY item_id, warehouse_id) l
                  ON l.item_id = b.item_id AND l.warehouse_id = b.warehouse_id
                WHERE COALESCE(b.on_hand, 0) <> COALESCE(l.total, 0)
                ORDER BY 1, 2
                """, (rs, i) -> new LedgerMismatch(rs.getLong(1), rs.getLong(2), rs.getBigDecimal(3),
                rs.getBigDecimal(4), "BALANCE"), storeId, storeId);
    }
}
