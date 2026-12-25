package com.stockledger.domain.stock;

import com.stockledger.domain.item.ItemService;
import com.stockledger.domain.stock.dto.ExpiringLotRow;
import com.stockledger.domain.stock.dto.ItemLotRow;
import com.stockledger.domain.stock.dto.LotRow;
import com.stockledger.domain.warehouse.WarehouseService;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 로트·유통기한 조회. 상태: 오늘(KST) 이전 EXPIRED, 오늘~SOON_DAYS일 뒤 SOON, 그 뒤 OK. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LotQueryService {

    static final int SOON_DAYS = 3;
    static final int EXPIRING_LIMIT = 50;
    static final int MAX_ITEMS = 100;
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final String STATUS = """
            CASE WHEN t.expires_on < ? THEN 'EXPIRED' WHEN t.expires_on <= ? THEN 'SOON' ELSE 'OK' END
            """;

    private final JdbcTemplate jdbc;
    private final ItemService itemService;
    private final WarehouseService warehouseService;

    /** 품목의 남은 로트(on_hand > 0), 유통기한 빠른 순. */
    public List<LotRow> lots(Long storeId, Long itemId, Long warehouseId) {
        itemService.get(storeId, itemId);
        warehouseService.get(storeId, warehouseId);
        LocalDate today = LocalDate.now(KST);
        return jdbc.query("SELECT t.id, t.expires_on, t.on_hand, " + STATUS + """
                        FROM stock_lot t WHERE t.item_id = ? AND t.warehouse_id = ? AND t.on_hand > 0
                        ORDER BY t.expires_on, t.id
                        """,
                (rs, i) -> new LotRow(rs.getLong(1), rs.getObject(2, LocalDate.class), rs.getBigDecimal(3),
                        rs.getString(4)),
                Date.valueOf(today), Date.valueOf(today.plusDays(SOON_DAYS)), itemId, warehouseId);
    }

    /** 여러 품목의 남은 로트(실사 화면). 다른 매장 품목은 결과에 없다. */
    public List<ItemLotRow> lots(Long storeId, Long warehouseId, List<Long> itemIds) {
        if (itemIds.isEmpty() || itemIds.size() > MAX_ITEMS) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "품목은 1~" + MAX_ITEMS + "개까지입니다.");
        }
        warehouseService.get(storeId, warehouseId);
        LocalDate today = LocalDate.now(KST);
        return jdbc.query("SELECT t.item_id, t.id, t.expires_on, t.on_hand, " + STATUS + """
                        FROM stock_lot t
                        WHERE t.store_id = ? AND t.warehouse_id = ? AND t.item_id = ANY (?) AND t.on_hand > 0
                        ORDER BY t.item_id, t.expires_on
                        """,
                (rs, i) -> new ItemLotRow(rs.getLong(1), rs.getLong(2), rs.getObject(3, LocalDate.class),
                        rs.getBigDecimal(4), rs.getString(5)),
                Date.valueOf(today), Date.valueOf(today.plusDays(SOON_DAYS)), storeId, warehouseId,
                itemIds.toArray(Long[]::new));
    }

    /** 로트 하나의 지금 수량(없으면 0). 소속 검증은 호출자. */
    public BigDecimal onHand(Long itemId, Long warehouseId, LocalDate expiresOn) {
        return jdbc.queryForList("""
                SELECT on_hand FROM stock_lot WHERE item_id = ? AND warehouse_id = ? AND expires_on = ?
                """, BigDecimal.class, itemId, warehouseId, Date.valueOf(expiresOn))
                .stream().findFirst().orElse(BigDecimal.ZERO);
    }

    /** 지났거나 SOON_DAYS일 안에 지나는 로트(활성 품목·창고), 유통기한·품목명 순 최대 EXPIRING_LIMIT건. */
    public List<ExpiringLotRow> expiring(Long storeId, Long warehouseId) {
        return expiring(storeId, warehouseId, LocalDate.now(KST));
    }

    List<ExpiringLotRow> expiring(Long storeId, Long warehouseId, LocalDate today) {
        if (warehouseId != null) {
            warehouseService.get(storeId, warehouseId);
        }
        return jdbc.query("SELECT t.id, i.id, i.name, i.sku, i.unit, w.id, w.name, t.expires_on, t.on_hand, "
                        + STATUS + """
                        FROM stock_lot t
                        JOIN item i ON i.id = t.item_id AND i.active
                        JOIN warehouse w ON w.id = t.warehouse_id AND w.active
                        WHERE t.store_id = ? AND t.on_hand > 0 AND t.expires_on <= ?
                          AND (CAST(? AS BIGINT) IS NULL OR t.warehouse_id = ?)
                        ORDER BY t.expires_on, i.name, t.id
                        LIMIT ?
                        """,
                (rs, i) -> new ExpiringLotRow(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getLong(6), rs.getString(7), rs.getObject(8, LocalDate.class),
                        rs.getBigDecimal(9), rs.getString(10)),
                Date.valueOf(today), Date.valueOf(today.plusDays(SOON_DAYS)), storeId,
                Date.valueOf(today.plusDays(SOON_DAYS)), warehouseId, warehouseId, EXPIRING_LIMIT);
    }
}
