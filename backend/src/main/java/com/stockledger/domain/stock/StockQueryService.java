package com.stockledger.domain.stock;

import com.stockledger.domain.item.ItemService;
import com.stockledger.domain.stock.dto.CategoryCount;
import com.stockledger.domain.stock.dto.LedgerRow;
import com.stockledger.domain.stock.dto.LedgerSearchCondition;
import com.stockledger.domain.stock.dto.StockRow;
import com.stockledger.domain.stock.dto.StockSearchCondition;
import com.stockledger.domain.warehouse.WarehouseService;
import com.stockledger.global.common.PageResponse;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StockQueryService {

    private final StockBalanceRepository balanceRepository;
    private final StockLedgerRepository ledgerRepository;
    private final ItemService itemService;
    private final WarehouseService warehouseService;
    private final JdbcTemplate jdbc;

    static final Duration RECENT_DAYS = Duration.ofDays(30);
    static final int RECENT_LIMIT = 8;
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    public PageResponse<StockRow> stocks(Long storeId, StockSearchCondition cond, Pageable pageable) {
        if (Boolean.TRUE.equals(cond.uncategorized()) && StringUtils.hasText(cond.category())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "분류와 '분류 없음'은 함께 고를 수 없습니다.");
        }
        return PageResponse.from(balanceRepository.search(storeId, cond, pageable));
    }

    public List<CategoryCount> categoryCounts(Long storeId, StockSearchCondition cond) {
        return balanceRepository.categoryCounts(storeId, cond);
    }

    public PageResponse<LedgerRow> ledger(Long storeId, Long itemId, LedgerSearchCondition cond, Pageable pageable) {
        itemService.get(storeId, itemId);
        return PageResponse.from(ledgerRepository.search(storeId, itemId, cond, pageable));
    }

    /** 매장 전체 원장(최근 처리 내역). */
    public PageResponse<LedgerRow> storeLedger(Long storeId, LedgerSearchCondition cond, Pageable pageable) {
        return PageResponse.from(ledgerRepository.search(storeId, null, cond, pageable));
    }

    /** 내가 이 창고에서 최근 30일 안에 처리한 활성 품목, 최근순 최대 8개. 처리자 인덱스(store_id, created_by, occurred_at)를 탄다. */
    public List<StockRow> recentItems(Long storeId, Long memberId, Long warehouseId) {
        return recentItems(storeId, memberId, warehouseId, Instant.now());
    }

    List<StockRow> recentItems(Long storeId, Long memberId, Long warehouseId, Instant now) {
        warehouseService.get(storeId, warehouseId);
        return jdbc.query("""
                SELECT i.id, i.sku, i.name, i.unit, w.id AS wid, w.name AS wname, b.on_hand, b.allocated,
                       b.in_transit, p.safety_stock, i.lot_tracked, i.pack_name, i.pack_size,
                       (SELECT min(t.expires_on) FROM stock_lot t WHERE t.item_id = i.id AND t.warehouse_id = w.id AND t.on_hand > 0) AS next_exp,
                       (SELECT COALESCE(sum(t.on_hand), 0) FROM stock_lot t WHERE t.item_id = i.id AND t.warehouse_id = w.id AND t.expires_on < ?) AS expired_qty
                FROM (SELECT item_id, max(occurred_at) AS last_at
                      FROM stock_ledger
                      WHERE store_id = ? AND created_by = ? AND warehouse_id = ? AND occurred_at >= ?
                      GROUP BY item_id) r
                JOIN item i ON i.id = r.item_id AND i.active
                JOIN warehouse w ON w.id = ?
                JOIN stock_balance b ON b.item_id = r.item_id AND b.warehouse_id = w.id
                LEFT JOIN stock_policy p ON p.item_id = r.item_id AND p.warehouse_id = w.id
                ORDER BY r.last_at DESC
                LIMIT ?
                """, (rs, n) -> new StockRow(rs.getLong("id"), rs.getString("sku"), rs.getString("name"),
                        rs.getString("unit"), rs.getLong("wid"), rs.getString("wname"), rs.getBigDecimal("on_hand"),
                        rs.getBigDecimal("allocated"), rs.getBigDecimal("on_hand").subtract(rs.getBigDecimal("allocated")),
                        rs.getBigDecimal("in_transit"), rs.getBigDecimal("safety_stock"), rs.getBoolean("lot_tracked"),
                        rs.getObject("next_exp", LocalDate.class), rs.getBigDecimal("expired_qty"),
                        rs.getString("pack_name"), rs.getBigDecimal("pack_size")),
                Date.valueOf(LocalDate.ofInstant(now, KST)), storeId, memberId, warehouseId,
                Timestamp.from(now.minus(RECENT_DAYS)), warehouseId, RECENT_LIMIT);
    }
}
