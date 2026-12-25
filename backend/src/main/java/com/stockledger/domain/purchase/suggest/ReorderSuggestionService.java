package com.stockledger.domain.purchase.suggest;

import com.stockledger.domain.item.Pack;
import com.stockledger.domain.supplier.SupplierService;
import com.stockledger.domain.warehouse.WarehouseService;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 권장 발주 수량(제안만, 자동 발주는 정책의 reorder_qty를 쓴다). 둘 다 묶음이 있으면 묶음 배수로 올린다.
 * 사용량 = 최근 28일 (출고 + 폐기 + 이동출고) 순합계(정정 행 상계), 기간 = (품목, 창고) 첫 원장부터 오늘까지 일수를 7~28로 자름.
 * 보유 = 가용 + 이동중 + 진행 중 발주(ORDERED·PARTIALLY_RECEIVED)의 남은 수량. DRAFT는 작성 중인 발주서와 겹쳐 뺀다.
 */
@Service
@RequiredArgsConstructor
public class ReorderSuggestionService {

    static final int WINDOW_DAYS = 28;
    static final int MIN_DAYS = 7;
    /** 다음 발주까지 버틸 일수(주 1회 발주 가정). */
    static final int COVER_DAYS = 7;
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final NamedParameterJdbcTemplate jdbc;
    private final WarehouseService warehouseService;
    private final SupplierService supplierService;

    @Transactional(readOnly = true)
    public List<ReorderSuggestion> suggest(Long storeId, Long warehouseId, Long supplierId, List<Long> itemIds,
                                           Instant now) {
        List<Long> ids = List.copyOf(new LinkedHashSet<>(itemIds == null ? List.of() : itemIds));
        if (ids.isEmpty() || ids.size() > 100) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "품목은 1~100개까지 고를 수 있습니다.");
        }
        warehouseService.get(storeId, warehouseId);
        Integer supplierLead = supplierId == null ? null : supplierService.get(storeId, supplierId).getLeadTimeDays();

        MapSqlParameterSource p = new MapSqlParameterSource()
                .addValue("store", storeId).addValue("wh", warehouseId).addValue("ids", ids)
                .addValue("since", Timestamp.from(now.minus(Duration.ofDays(WINDOW_DAYS))))
                .addValue("now", Timestamp.from(now));
        Map<Long, ReorderSuggestion> byItem = new HashMap<>();
        jdbc.query("""
                SELECT i.id AS item_id, i.pack_name, i.pack_size,
                       COALESCE(b.on_hand - b.allocated, 0) AS available,
                       COALESCE(b.in_transit, 0) AS in_transit,
                       COALESCE(p.safety_stock, 0) AS safety_stock,
                       s.lead_time_days AS policy_lead,
                       (SELECT MIN(l.occurred_at) FROM stock_ledger l
                         WHERE l.item_id = i.id AND l.warehouse_id = :wh) AS first_at,
                       (SELECT COALESCE(-SUM(l.qty), 0) FROM stock_ledger l
                         WHERE l.item_id = i.id AND l.warehouse_id = :wh
                           AND l.type IN ('ISSUE', 'DISPOSAL', 'TRANSFER_OUT')
                           AND l.occurred_at >= :since AND l.occurred_at < :now) AS used,
                       (SELECT COALESCE(SUM(pol.ordered_qty - pol.received_qty), 0)
                          FROM purchase_order_line pol JOIN purchase_order po ON po.id = pol.po_id
                         WHERE pol.item_id = i.id AND pol.warehouse_id = :wh
                           AND po.status IN ('ORDERED', 'PARTIALLY_RECEIVED')) AS on_order
                  FROM item i
                  LEFT JOIN stock_balance b ON b.item_id = i.id AND b.warehouse_id = :wh
                  LEFT JOIN stock_policy p ON p.item_id = i.id AND p.warehouse_id = :wh
                  LEFT JOIN supplier s ON s.id = p.supplier_id
                 WHERE i.store_id = :store AND i.id IN (:ids)
                """, p, rs -> {
            long itemId = rs.getLong("item_id");
            Timestamp first = rs.getTimestamp("first_at");
            int lead = supplierLead != null ? supplierLead : rs.getObject("policy_lead") == null ? 0 : rs.getInt("policy_lead");
            byItem.put(itemId, calculate(itemId, rs.getBigDecimal("used"), first == null ? null : first.toInstant(),
                    now, lead, rs.getBigDecimal("safety_stock"), rs.getBigDecimal("available"),
                    rs.getBigDecimal("in_transit"), rs.getBigDecimal("on_order"),
                    Pack.of(rs.getString("pack_name"), rs.getBigDecimal("pack_size"))));
        });
        if (byItem.size() != ids.size()) {
            throw new BusinessException(ErrorCode.ITEM_NOT_FOUND);
        }
        return ids.stream().map(byItem::get).toList();
    }

    static ReorderSuggestion calculate(long itemId, BigDecimal used, Instant firstAt, Instant now, int lead,
                                       BigDecimal safety, BigDecimal available, BigDecimal inTransit,
                                       BigDecimal onOrder, Pack pack) {
        LocalDate today = LocalDate.ofInstant(now, KST);
        long sinceFirst = firstAt == null ? 0 : ChronoUnit.DAYS.between(LocalDate.ofInstant(firstAt, KST), today);
        int days = (int) Math.max(MIN_DAYS, Math.min(WINDOW_DAYS, sinceFirst));
        BigDecimal daily = used.divide(BigDecimal.valueOf(days), 3, RoundingMode.HALF_UP);
        BigDecimal suggested = null;
        if (used.signum() > 0) {
            BigDecimal target = daily.multiply(BigDecimal.valueOf(lead + COVER_DAYS)).add(safety);
            BigDecimal have = available.add(inTransit).add(onOrder);
            BigDecimal shortage = target.subtract(have).max(BigDecimal.ZERO);
            suggested = pack != null ? pack.ceil(shortage) : shortage.setScale(0, RoundingMode.CEILING);
        }
        return new ReorderSuggestion(itemId, daily, days, lead, safety, available, inTransit, onOrder, suggested,
                pack == null ? null : pack.name(), pack == null ? null : pack.size());
    }
}
