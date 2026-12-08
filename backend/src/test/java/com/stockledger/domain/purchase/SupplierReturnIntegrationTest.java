package com.stockledger.domain.purchase;

import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createMember;
import static com.stockledger.support.TestFixtures.createSupplier;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.postWithKey;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class SupplierReturnIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    Owner owner;
    long warehouseId;
    long beanId;
    long poId;
    long beanLine;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        long supplierId = createSupplier(mvc, owner.token(), "원두상사");
        warehouseId = createWarehouse(mvc, owner.token(), "본점 창고");
        beanId = createItem(mvc, owner.token(), "BEAN-1", "원두");
        JsonNode po = postJson(mvc, owner.token(), "/api/purchase-orders", Map.of("supplierId", supplierId,
                "warehouseId", warehouseId, "lines", List.of(Map.of("itemId", beanId, "qty", "10"))), 201);
        poId = po.get("id").asLong();
        beanLine = po.get("lines").get(0).get("lineId").asLong();
        postJson(mvc, owner.token(), "/api/purchase-orders/" + poId + "/confirm", Map.of(), 200);
    }

    private void receive(String qty) throws Exception {
        postWithKey(mvc, owner.token(), "/api/purchase-orders/" + poId + "/receipts",
                Map.of("lines", List.of(Map.of("lineId", beanLine, "qty", qty))), newKey(), 201);
    }

    private JsonNode returnOut(String token, String qty, int status) throws Exception {
        return postWithKey(mvc, token, "/api/purchase-orders/" + poId + "/returns",
                Map.of("lineId", beanLine, "qty", qty, "memo", "곰팡이"), newKey(), status);
    }

    private BigDecimal returnedQty() {
        return jdbc.queryForObject("select returned_qty from purchase_order_line where id = ?", BigDecimal.class,
                beanLine);
    }

    private BigDecimal returnOutSum() {
        return jdbc.queryForObject(
                "select coalesce(sum(qty), 0) from stock_ledger where type = 'RETURN_OUT' and item_id = ?",
                BigDecimal.class, beanId);
    }

    @Test
    void 입고분_내에서_반품하면_재고_감소_원장_RETURN_OUT() throws Exception {
        receive("6");
        JsonNode res = returnOut(owner.token(), "2", 201);
        assertThat(res.get("type").asText()).isEqualTo("RETURN_OUT");
        assertThat(res.get("qty").decimalValue()).isEqualByComparingTo("-2");
        assertThat(res.get("onHand").decimalValue()).isEqualByComparingTo("4");

        Map<String, Object> row = jdbc.queryForMap("select ref_type, ref_id, memo from stock_ledger where id = ?",
                res.get("ledgerId").asLong());
        assertThat(row.get("ref_type")).isEqualTo("PURCHASE_ORDER_LINE");
        assertThat(((Number) row.get("ref_id")).longValue()).isEqualTo(beanLine);
        assertThat(row.get("memo")).isEqualTo("곰팡이");

        JsonNode detail = getJson(mvc, owner.token(), "/api/purchase-orders/" + poId, 200);
        assertThat(detail.get("status").asText()).isEqualTo("PARTIALLY_RECEIVED"); // 상태는 그대로
        assertThat(detail.get("lines").get(0).get("returnedQty").decimalValue()).isEqualByComparingTo("2");
        assertThat(detail.get("lines").get(0).get("remaining").decimalValue()).isEqualByComparingTo("4");
    }

    @Test
    void 누적_반품이_입고를_넘으면_400() throws Exception {
        receive("5");
        returnOut(owner.token(), "3", 201);
        JsonNode err = returnOut(owner.token(), "2.5", 400);
        assertThat(err.get("code").asText()).isEqualTo("RETURN_EXCEEDS_RECEIVED");
        returnOut(owner.token(), "2", 201);
        assertThat(returnedQty()).isEqualByComparingTo("5");
    }

    @Test
    void ORDERED_반품은_409() throws Exception {
        assertThat(returnOut(owner.token(), "1", 409).get("code").asText()).isEqualTo("INVALID_PO_STATUS");
    }

    @Test
    void RECEIVED와_CLOSED도_반품_가능() throws Exception {
        receive("4");
        postJson(mvc, owner.token(), "/api/purchase-orders/" + poId + "/close", Map.of(), 200);
        returnOut(owner.token(), "1", 201);
        assertThat(getJson(mvc, owner.token(), "/api/purchase-orders/" + poId, 200).get("status").asText())
                .isEqualTo("CLOSED");
    }

    @Test
    void 가용부족이면_409_INSUFFICIENT_STOCK() throws Exception {
        receive("5");
        postWithKey(mvc, owner.token(), "/api/issues",
                Map.of("itemId", beanId, "warehouseId", warehouseId, "qty", "4", "purpose", "SALE"), newKey(), 201);
        assertThat(returnOut(owner.token(), "3", 409).get("code").asText()).isEqualTo("INSUFFICIENT_STOCK");
        assertThat(returnedQty()).isEqualByComparingTo("0");
    }

    @Test
    void 원장_RETURN_OUT_합은_returned_합() throws Exception {
        receive("10");
        returnOut(owner.token(), "1.5", 201);
        returnOut(owner.token(), "2", 201);
        returnOut(owner.token(), "7", 400);
        assertThat(returnOutSum().negate()).isEqualByComparingTo(returnedQty()).isEqualByComparingTo("3.5");
    }

    @Test
    void RETURN_OUT_정정은_409() throws Exception {
        receive("5");
        long ledgerId = returnOut(owner.token(), "1", 201).get("ledgerId").asLong();
        JsonNode err = postWithKey(mvc, owner.token(), "/api/ledger/" + ledgerId + "/reverse", Map.of(), newKey(),
                409);
        assertThat(err.get("code").asText()).isEqualTo("REVERSE_NOT_ALLOWED");
    }

    @Test
    void memo_없으면_400() throws Exception {
        receive("5");
        Map<String, Object> body = new HashMap<>(Map.of("lineId", beanLine, "qty", "1"));
        postWithKey(mvc, owner.token(), "/api/purchase-orders/" + poId + "/returns", body, newKey(), 400);
        body.put("memo", "  ");
        postWithKey(mvc, owner.token(), "/api/purchase-orders/" + poId + "/returns", body, newKey(), 400);
    }

    @Test
    void staff_반품_가능_다른_매장은_404() throws Exception {
        receive("5");
        returnOut(createMember(mvc, owner.token(), "STAFF"), "1", 201);
        assertThat(returnOut(signup(mvc).token(), "1", 404).get("code").asText())
                .isEqualTo("PURCHASE_ORDER_NOT_FOUND");
    }

    @Test
    void 같은_키_재요청은_반품_1번() throws Exception {
        receive("5");
        String key = newKey();
        Map<String, Object> body = Map.of("lineId", beanLine, "qty", "1", "memo", "파손");
        String url = "/api/purchase-orders/" + poId + "/returns";
        JsonNode first = postWithKey(mvc, owner.token(), url, body, key, 201);
        assertThat(postWithKey(mvc, owner.token(), url, body, key, 201)).isEqualTo(first);
        assertThat(returnedQty()).isEqualByComparingTo("1");
    }
}
