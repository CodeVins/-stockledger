package com.stockledger.domain.count;

import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createMember;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.openStock;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.postWithKey;
import static com.stockledger.support.TestFixtures.putJson;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** 기본 데이터: 본점 원두 10·우유 5. */
@IntegrationTest
class StockCountIntegrationTest {

    @Autowired MockMvc mvc;

    Owner owner;
    long main;
    long branch;
    long bean;
    long milk;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        main = createWarehouse(mvc, owner.token(), "본점");
        branch = createWarehouse(mvc, owner.token(), "1호점");
        bean = createItem(mvc, owner.token(), "BEAN", "원두");
        milk = createItem(mvc, owner.token(), "MILK", "우유");
        openStock(mvc, owner.token(), bean, main, "10");
        openStock(mvc, owner.token(), milk, main, "5");
    }

    @Test
    void 실사_시작_입력_확정하면_차이만큼_ADJUSTMENT_COUNT_원장() throws Exception {
        long id = start(owner.token(), main, 201).get("id").asLong();
        JsonNode line = put(owner.token(), id, bean, "8", 200).get("lines").get(0);
        assertThat(line.get("bookQty").decimalValue()).isEqualByComparingTo("10");
        assertThat(line.get("diff").decimalValue()).isEqualByComparingTo("-2");

        JsonNode done = complete(owner.token(), id, 200);
        assertThat(done.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(onHand(bean, main)).isEqualByComparingTo("8");

        JsonNode ledger = latestLedger(bean);
        assertThat(ledger.get("type").asText()).isEqualTo("ADJUSTMENT");
        assertThat(ledger.get("reason").asText()).isEqualTo("COUNT");
        assertThat(ledger.get("qty").decimalValue()).isEqualByComparingTo("-2");
    }

    @Test
    void 확정은_차이만_더해_실사_중_출고를_지우지_않는다() throws Exception {
        long id = start(owner.token(), main, 201).get("id").asLong();
        put(owner.token(), id, bean, "8", 200);
        issue(bean, main, "1");
        complete(owner.token(), id, 200);
        assertThat(onHand(bean, main)).isEqualByComparingTo("7");
    }

    @Test
    void 확정_중_가용_부족이면_전부_롤백() throws Exception {
        postWithKey(mvc, owner.token(), "/api/transfers", Map.of("fromWarehouseId", main, "toWarehouseId", branch,
                "lines", List.of(Map.of("itemId", bean, "qty", 9))), newKey(), 201);
        long id = start(owner.token(), main, 201).get("id").asLong();
        put(owner.token(), id, milk, "4", 200);
        put(owner.token(), id, bean, "0", 200);

        JsonNode err = complete(owner.token(), id, 409);
        assertThat(err.get("code").asText()).isEqualTo("INSUFFICIENT_STOCK");
        assertThat(detail(id).get("status").asText()).isEqualTo("OPEN");
        assertThat(onHand(bean, main)).isEqualByComparingTo("10");
        assertThat(onHand(milk, main)).isEqualByComparingTo("5");
    }

    @Test
    void 창고당_진행_중_실사는_하나() throws Exception {
        start(owner.token(), main, 201);
        assertThat(start(owner.token(), main, 409).get("code").asText()).isEqualTo("COUNT_ALREADY_OPEN");
        start(owner.token(), branch, 201);
    }

    @Test
    void 같은_품목_다시_입력하면_덮어쓴다() throws Exception {
        long id = start(owner.token(), main, 201).get("id").asLong();
        put(owner.token(), id, bean, "5", 200);
        issue(bean, main, "1");
        JsonNode lines = put(owner.token(), id, bean, "6", 200).get("lines");
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).get("countedQty").decimalValue()).isEqualByComparingTo("6");
        assertThat(lines.get(0).get("bookQty").decimalValue()).isEqualByComparingTo("9");
    }

    @Test
    void 세지_않은_품목은_그대로_줄_삭제도_가능() throws Exception {
        long id = start(owner.token(), main, 201).get("id").asLong();
        put(owner.token(), id, bean, "8", 200);
        put(owner.token(), id, milk, "1", 200);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/api/stock-counts/" + id + "/lines/" + milk)
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());
        complete(owner.token(), id, 200);
        assertThat(onHand(bean, main)).isEqualByComparingTo("8");
        assertThat(onHand(milk, main)).isEqualByComparingTo("5");
    }

    @Test
    void 직원은_입력은_가능하고_확정_취소는_403() throws Exception {
        String staff = createMember(mvc, owner.token(), "STAFF");
        long id = start(staff, main, 201).get("id").asLong();
        put(staff, id, bean, "9", 200);
        complete(staff, id, 403);
        postJson(mvc, staff, "/api/stock-counts/" + id + "/cancel", Map.of(), 403);
        assertThat(postJson(mvc, owner.token(), "/api/stock-counts/" + id + "/cancel", Map.of(), 200)
                .get("status").asText()).isEqualTo("CANCELED");
        assertThat(onHand(bean, main)).isEqualByComparingTo("10");
    }

    @Test
    void 다른_매장_실사는_404() throws Exception {
        long id = start(owner.token(), main, 201).get("id").asLong();
        Owner other = signup(mvc);
        assertThat(getJson(mvc, other.token(), "/api/stock-counts/" + id, 404).get("code").asText())
                .isEqualTo("STOCK_COUNT_NOT_FOUND");
        start(other.token(), main, 404);
    }

    @Test
    void 확정된_실사_원장은_정정_불가() throws Exception {
        long id = start(owner.token(), main, 201).get("id").asLong();
        put(owner.token(), id, bean, "8", 200);
        complete(owner.token(), id, 200);
        long ledgerId = latestLedger(bean).get("id").asLong();
        assertThat(postWithKey(mvc, owner.token(), "/api/ledger/" + ledgerId + "/reverse", Map.of(), newKey(), 409)
                .get("code").asText()).isEqualTo("REVERSE_NOT_ALLOWED");
    }

    @Test
    void 완료_후_입력은_409_INVALID_COUNT_STATUS() throws Exception {
        long id = start(owner.token(), main, 201).get("id").asLong();
        put(owner.token(), id, bean, "8", 200);
        complete(owner.token(), id, 200);
        assertThat(put(owner.token(), id, milk, "1", 409).get("code").asText()).isEqualTo("INVALID_COUNT_STATUS");
        assertThat(complete(owner.token(), id, 409).get("code").asText()).isEqualTo("INVALID_COUNT_STATUS");
    }

    @Test
    void 목록은_차이_있는_줄_수를_보여준다() throws Exception {
        long id = start(owner.token(), main, 201).get("id").asLong();
        put(owner.token(), id, bean, "10", 200);
        put(owner.token(), id, milk, "4", 200);
        JsonNode row = getJson(mvc, owner.token(), "/api/stock-counts?warehouseId=" + main, 200).get("content").get(0);
        assertThat(row.get("id").asLong()).isEqualTo(id);
        assertThat(row.get("warehouseName").asText()).isEqualTo("본점");
        assertThat(row.get("lineCount").asLong()).isEqualTo(2);
        assertThat(row.get("diffCount").asLong()).isEqualTo(1);
    }

    private JsonNode start(String token, long warehouseId, int status) throws Exception {
        return postJson(mvc, token, "/api/stock-counts", Map.of("warehouseId", warehouseId, "memo", "월말 실사"), status);
    }

    private JsonNode put(String token, long id, long itemId, String qty, int status) throws Exception {
        return putJson(mvc, token, "/api/stock-counts/" + id + "/lines/" + itemId,
                Map.of("countedQty", new BigDecimal(qty)), status);
    }

    private JsonNode complete(String token, long id, int status) throws Exception {
        return postWithKey(mvc, token, "/api/stock-counts/" + id + "/complete", Map.of(), newKey(), status);
    }

    private JsonNode detail(long id) throws Exception {
        return getJson(mvc, owner.token(), "/api/stock-counts/" + id, 200);
    }

    private void issue(long itemId, long warehouseId, String qty) throws Exception {
        postWithKey(mvc, owner.token(), "/api/issues", Map.of("itemId", itemId, "warehouseId", warehouseId,
                "qty", new BigDecimal(qty), "purpose", "SALE"), newKey(), 201);
    }

    private BigDecimal onHand(long itemId, long warehouseId) throws Exception {
        for (JsonNode row : getJson(mvc, owner.token(), "/api/stocks?warehouseId=" + warehouseId + "&size=100", 200)
                .get("content")) {
            if (row.get("itemId").asLong() == itemId) {
                return row.get("onHand").decimalValue();
            }
        }
        return BigDecimal.ZERO;
    }

    private JsonNode latestLedger(long itemId) throws Exception {
        return getJson(mvc, owner.token(), "/api/stocks/" + itemId + "/ledger", 200).get("content").get(0);
    }
}
