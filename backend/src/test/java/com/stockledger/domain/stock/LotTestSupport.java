package com.stockledger.domain.stock;

import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.postWithKey;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** 로트 테스트 공용: 관리 품목 만들기, 날짜 붙여 넣기, 로트·잔액 읽기. */
public final class LotTestSupport {

    public static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));

    private LotTestSupport() {
    }

    public static long createLotItem(MockMvc mvc, String token, String sku, String name) throws Exception {
        return postJson(mvc, token, "/api/items",
                Map.of("sku", sku, "name", name, "unit", "개", "lotTracked", true), 201).get("id").asLong();
    }

    /** 고객 반품으로 로트를 만든다(과거 날짜도 허용 → 지난 로트 만들기에 쓴다). */
    public static JsonNode returnIn(MockMvc mvc, String token, long itemId, long wh, Object qty, LocalDate expiresOn)
            throws Exception {
        return postWithKey(mvc, token, "/api/returns", Map.of("itemId", itemId, "warehouseId", wh, "qty", qty,
                "memo", "반품", "expiresOn", expiresOn.toString()), newKey(), 201);
    }

    public static Map<String, Object> body(long itemId, long wh, Object qty, Object... extra) {
        Map<String, Object> m = new HashMap<>(Map.of("itemId", itemId, "warehouseId", wh, "qty", qty));
        for (int i = 0; i < extra.length; i += 2) {
            m.put((String) extra[i], extra[i + 1]);
        }
        return m;
    }

    public static BigDecimal lotQty(JdbcTemplate jdbc, long itemId, long wh, LocalDate expiresOn) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(on_hand), 0) FROM stock_lot WHERE item_id = ? AND warehouse_id = ? AND expires_on = ?
                """, BigDecimal.class, itemId, wh, expiresOn);
    }

    public static long lotId(JdbcTemplate jdbc, long itemId, long wh, LocalDate expiresOn) {
        return jdbc.queryForObject("SELECT id FROM stock_lot WHERE item_id = ? AND warehouse_id = ? AND expires_on = ?",
                Long.class, itemId, wh, expiresOn);
    }

    public static BigDecimal lotSum(JdbcTemplate jdbc, long itemId, long wh) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(on_hand), 0) FROM stock_lot WHERE item_id = ? AND warehouse_id = ?",
                BigDecimal.class, itemId, wh);
    }

    public static BigDecimal onHand(JdbcTemplate jdbc, long itemId, long wh) {
        return jdbc.queryForObject("SELECT on_hand FROM stock_balance WHERE item_id = ? AND warehouse_id = ?",
                BigDecimal.class, itemId, wh);
    }
}
