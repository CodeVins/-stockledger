package com.stockledger.domain.count;

import static com.stockledger.domain.stock.LotTestSupport.TODAY;
import static com.stockledger.domain.stock.LotTestSupport.body;
import static com.stockledger.domain.stock.LotTestSupport.createLotItem;
import static com.stockledger.domain.stock.LotTestSupport.lotQty;
import static com.stockledger.domain.stock.LotTestSupport.returnIn;
import static com.stockledger.support.TestFixtures.bearer;
import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.patchJson;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.postWithKey;
import static com.stockledger.support.TestFixtures.putJson;
import static com.stockledger.support.TestFixtures.readJson;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.domain.report.LedgerReconcileService;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** 유통기한 관리 품목의 날짜별 실사. 모든 테스트 끝에 로트·잔액·원장 정합성을 확인한다. */
@IntegrationTest
class StockCountLotIntegrationTest {

    static final LocalDate D1 = TODAY.plusDays(1);
    static final LocalDate D8 = TODAY.plusDays(8);

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired LedgerReconcileService reconcile;

    Owner owner;
    long wh;
    long milk;
    long cup;
    long countId;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        wh = createWarehouse(mvc, owner.token(), "본점");
        milk = createLotItem(mvc, owner.token(), "MILK", "우유");
        cup = createItem(mvc, owner.token(), "CUP", "컵");
        countId = postJson(mvc, owner.token(), "/api/stock-counts", Map.of("warehouseId", wh), 201).get("id").asLong();
    }

    @AfterEach
    void 정합성() {
        assertThat(reconcile.mismatches(owner.storeId())).isEmpty();
    }

    private void in(Object qty, LocalDate d) throws Exception {
        returnIn(mvc, owner.token(), milk, wh, qty, d);
    }

    private JsonNode put(long item, Object qty, LocalDate d, int status) throws Exception {
        Map<String, Object> m = new HashMap<>(Map.of("countedQty", qty));
        if (d != null) {
            m.put("expiresOn", d.toString());
        }
        return putJson(mvc, owner.token(), "/api/stock-counts/" + countId + "/lines/" + item, m, status);
    }

    private JsonNode remove(long item, LocalDate d, int status) throws Exception {
        return readJson(mvc.perform(delete("/api/stock-counts/" + countId + "/lines/" + item
                        + (d == null ? "" : "?expiresOn=" + d)).header("Authorization", bearer(owner.token())))
                .andExpect(status().is(status)).andReturn());
    }

    private JsonNode complete(int status) throws Exception {
        return postWithKey(mvc, owner.token(), "/api/stock-counts/" + countId + "/complete", Map.of(), newKey(), status);
    }

    private BigDecimal lot(LocalDate d) {
        return lotQty(jdbc, milk, wh, d);
    }

    @Test
    void 날짜별로_세어_그_로트만_조정() throws Exception {
        in(2, D1);
        in(10, D8);
        put(milk, 2, D1, 200);
        JsonNode line = put(milk, 9, D8, 200).get("lines").get(1);
        assertThat(line.get("lotTracked").asBoolean()).isTrue();
        assertThat(line.get("expiresOn").asText()).isEqualTo(D8.toString());
        assertThat(line.get("bookQty").decimalValue()).isEqualByComparingTo("10");

        complete(200);

        assertThat(lot(D1)).isEqualByComparingTo("2");
        assertThat(lot(D8)).isEqualByComparingTo("9");
        assertThat(jdbc.queryForList("SELECT qty FROM stock_ledger WHERE item_id = ? AND reason = 'COUNT'",
                BigDecimal.class, milk)).singleElement()
                .satisfies(q -> assertThat(q).isEqualByComparingTo("-1"));
        JsonNode row = getJson(mvc, owner.token(), "/api/stock-counts", 200).get("content").get(0);
        assertThat(row.get("lineCount").asInt()).isEqualTo(1);
        assertThat(row.get("diffCount").asInt()).isEqualTo(1);
    }

    @Test
    void 세지_않은_날짜는_그대로() throws Exception {
        in(2, D1);
        in(10, D8);
        put(milk, 0, D1, 200);
        complete(200);
        assertThat(lot(D1)).isEqualByComparingTo("0");
        assertThat(lot(D8)).isEqualByComparingTo("10");
    }

    @Test
    void 장부에_없는_날짜_추가() throws Exception {
        LocalDate d = TODAY.plusDays(20);
        assertThat(put(milk, 3, d, 200).get("lines").get(0).get("bookQty").decimalValue()).isEqualByComparingTo("0");
        complete(200);
        assertThat(lot(d)).isEqualByComparingTo("3");
    }

    @Test
    void 합계가_같은_날짜_교정은_전부_할당돼도_확정() throws Exception {
        long other = createWarehouse(mvc, owner.token(), "지점");
        in(3, D1);
        postWithKey(mvc, owner.token(), "/api/transfers", Map.of("fromWarehouseId", wh, "toWarehouseId", other,
                "lines", List.of(Map.of("itemId", milk, "qty", 3))), newKey(), 201);
        put(milk, 0, D1, 200);
        put(milk, 3, D8, 200);
        complete(200);
        assertThat(lot(D1)).isEqualByComparingTo("0");
        assertThat(lot(D8)).isEqualByComparingTo("3");
    }

    @Test
    void 세는_사이_팔린_로트가_모자라면_전부_롤백() throws Exception {
        in(5, D1);
        in(5, D8);
        put(milk, 0, D1, 200);
        put(milk, 6, D8, 200);
        postWithKey(mvc, owner.token(), "/api/issues", body(milk, wh, 2, "purpose", "SALE"), newKey(), 201);
        assertThat(complete(409).get("code").asText()).isEqualTo("INSUFFICIENT_STOCK");
        assertThat(lot(D1)).isEqualByComparingTo("3");
        assertThat(lot(D8)).isEqualByComparingTo("5");
        assertThat(jdbc.queryForObject("SELECT status FROM stock_count WHERE id = ?", String.class, countId))
                .isEqualTo("OPEN");
    }

    @Test
    void 날짜_규칙() throws Exception {
        assertThat(put(milk, 1, null, 400).get("code").asText()).isEqualTo("EXPIRY_REQUIRED");
        assertThat(put(cup, 1, D1, 400).get("code").asText()).isEqualTo("INVALID_INPUT");
        assertThat(remove(milk, null, 400).get("code").asText()).isEqualTo("EXPIRY_REQUIRED");
        assertThat(remove(cup, D1, 400).get("code").asText()).isEqualTo("INVALID_INPUT");
    }

    @Test
    void 같은_날짜는_덮어쓰고_날짜별로_지운다() throws Exception {
        in(2, D1);
        put(milk, 1, D1, 200);
        put(milk, 4, D8, 200);
        JsonNode lines = put(milk, 2, D1, 200).get("lines");
        assertThat(lines).hasSize(2);
        assertThat(lines.get(0).get("countedQty").decimalValue()).isEqualByComparingTo("2");
        JsonNode left = remove(milk, D1, 200).get("lines");
        assertThat(left).hasSize(1);
        assertThat(left.get(0).get("expiresOn").asText()).isEqualTo(D8.toString());
    }

    @Test
    void 센_뒤_표시가_바뀐_줄은_확정_409() throws Exception {
        put(cup, 3, null, 200);
        put(milk, 4, D8, 200);
        patchJson(mvc, owner.token(), "/api/items/" + cup, Map.of("lotTracked", true), 200);
        patchJson(mvc, owner.token(), "/api/items/" + milk, Map.of("lotTracked", false), 200);

        JsonNode res = complete(409);

        assertThat(res.get("code").asText()).isEqualTo("COUNT_LINE_OUTDATED");
        assertThat(res.get("message").asText()).contains("컵", "우유");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM stock_ledger WHERE item_id IN (?, ?)", Integer.class,
                cup, milk)).isZero();
        remove(cup, null, 200);
        assertThat(remove(milk, D8, 200).get("lines")).isEmpty();
        assertThat(complete(200).get("status").asText()).isEqualTo("COMPLETED");
    }
}
