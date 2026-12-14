package com.stockledger.domain.stock;

import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createMember;
import static com.stockledger.support.TestFixtures.createSupplier;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.openStock;
import static com.stockledger.support.TestFixtures.postWithKey;
import static com.stockledger.support.TestFixtures.putJson;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class StockQueryIntegrationTest {

    @Autowired MockMvc mvc;

    Owner owner;
    long bean;
    long milk;
    long store1;
    long store2;
    long supplier;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        bean = createItem(mvc, owner.token(), "BEAN-1", "원두");
        milk = createItem(mvc, owner.token(), "MILK-1", "우유");
        store1 = createWarehouse(mvc, owner.token(), "1호점");
        store2 = createWarehouse(mvc, owner.token(), "2호점");
        supplier = createSupplier(mvc, owner.token(), "원두상사");
    }

    private void policy(long item, long warehouse, int safety) throws Exception {
        putJson(mvc, owner.token(), "/api/items/" + item + "/policies/" + warehouse,
                Map.of("supplierId", supplier, "safetyStock", safety, "reorderQty", 10), 200);
    }

    private JsonNode issue(String token, long item, long warehouse, String qty) throws Exception {
        return postWithKey(mvc, token, "/api/issues",
                Map.of("itemId", item, "warehouseId", warehouse, "qty", qty, "purpose", "SALE"), newKey(), 201);
    }

    private java.util.List<String> rows(JsonNode page, String field) {
        return page.get("content").findValuesAsText(field);
    }

    @Test
    void 현재고_목록_창고_필터와_가용() throws Exception {
        openStock(mvc, owner.token(), bean, store1, "10");
        openStock(mvc, owner.token(), milk, store2, "4");
        issue(owner.token(), bean, store1, "2.5");

        JsonNode all = getJson(mvc, owner.token(), "/api/stocks", 200);
        assertThat(all.get("totalElements").asLong()).isEqualTo(2);

        JsonNode only1 = getJson(mvc, owner.token(), "/api/stocks?warehouseId=" + store1, 200);
        assertThat(only1.get("content")).hasSize(1);
        JsonNode row = only1.get("content").get(0);
        assertThat(row.get("sku").asText()).isEqualTo("BEAN-1");
        assertThat(row.get("warehouseName").asText()).isEqualTo("1호점");
        assertThat(row.get("onHand").decimalValue()).isEqualByComparingTo("7.5");
        assertThat(row.get("available").decimalValue()).isEqualByComparingTo("7.5");
        assertThat(row.get("inTransit").decimalValue()).isEqualByComparingTo("0");
        assertThat(row.get("safetyStock").isNull()).isTrue();

        assertThat(rows(getJson(mvc, owner.token(), "/api/stocks?keyword=milk", 200), "sku"))
                .containsExactly("MILK-1");
    }

    @Test
    void 정책만_있고_재고_0인_품목도_미달_목록에_나온다() throws Exception {
        policy(milk, store1, 3);
        JsonNode below = getJson(mvc, owner.token(), "/api/stocks?belowSafety=true", 200);
        assertThat(rows(below, "sku")).containsExactly("MILK-1");
        assertThat(below.get("content").get(0).get("onHand").decimalValue()).isEqualByComparingTo("0");
        assertThat(below.get("content").get(0).get("safetyStock").decimalValue()).isEqualByComparingTo("3");
    }

    @Test
    void belowSafety는_가용이_안전재고_미만만() throws Exception {
        openStock(mvc, owner.token(), bean, store1, "5");
        openStock(mvc, owner.token(), milk, store1, "2");
        policy(bean, store1, 5);
        policy(milk, store1, 3);

        assertThat(rows(getJson(mvc, owner.token(), "/api/stocks?belowSafety=true", 200), "sku"))
                .containsExactly("MILK-1");
    }

    @Test
    void 다른_매장_재고는_안_보인다() throws Exception {
        openStock(mvc, owner.token(), bean, store1, "5");
        Owner other = signup(mvc);
        assertThat(getJson(mvc, other.token(), "/api/stocks", 200).get("totalElements").asLong()).isZero();
    }

    @Test
    void 원장_이력_최신순과_처리자_이름() throws Exception {
        openStock(mvc, owner.token(), bean, store1, "5");
        String staff = createMember(mvc, owner.token(), "STAFF");
        issue(staff, bean, store1, "1");

        JsonNode page = getJson(mvc, owner.token(), "/api/stocks/" + bean + "/ledger", 200);
        assertThat(rows(page, "type")).containsExactly("ISSUE", "ADJUSTMENT");
        JsonNode latest = page.get("content").get(0);
        assertThat(latest.get("createdByName").asText()).isEqualTo("직원");
        assertThat(latest.get("warehouseName").asText()).isEqualTo("1호점");
        assertThat(latest.get("reason").asText()).isEqualTo("SALE");
        assertThat(page.get("content").get(1).get("createdByName").asText()).isEqualTo("사장");
        assertThat(page.get("size").asInt()).isEqualTo(50);
    }

    @Test
    void 매장_전체_원장은_품목을_가리지_않고_최신순_품목_이름_포함() throws Exception {
        openStock(mvc, owner.token(), bean, store1, "5");
        openStock(mvc, owner.token(), milk, store2, "3");
        String staff = createMember(mvc, owner.token(), "STAFF");
        issue(staff, bean, store1, "1");

        JsonNode page = getJson(mvc, owner.token(), "/api/ledger", 200);
        assertThat(rows(page, "itemName")).containsExactly("원두", "우유", "원두");
        JsonNode latest = page.get("content").get(0);
        assertThat(latest.get("sku").asText()).isEqualTo("BEAN-1");
        assertThat(latest.get("unit").asText()).isEqualTo("kg");
        assertThat(latest.get("createdByName").asText()).isEqualTo("직원");
        assertThat(page.get("size").asInt()).isEqualTo(50);

        assertThat(rows(getJson(mvc, owner.token(), "/api/ledger?warehouseId=" + store2, 200), "itemName"))
                .containsExactly("우유");
    }

    @Test
    void 매장_전체_원장은_다른_매장_기록이_안_보이고_직원은_403() throws Exception {
        openStock(mvc, owner.token(), bean, store1, "5");
        Owner other = signup(mvc);
        assertThat(getJson(mvc, other.token(), "/api/ledger", 200).get("totalElements").asInt()).isZero();
        String staff = createMember(mvc, owner.token(), "STAFF");
        getJson(mvc, staff, "/api/ledger", 403);
    }

    @Test
    void 원장_처리자_필터() throws Exception {
        openStock(mvc, owner.token(), bean, store1, "5");
        String staff = createMember(mvc, owner.token(), "STAFF");
        long staffId = getJson(mvc, staff, "/api/members/me", 200).get("id").asLong();
        issue(staff, bean, store1, "1");

        JsonNode page = getJson(mvc, owner.token(), "/api/stocks/" + bean + "/ledger?memberId=" + staffId, 200);
        assertThat(rows(page, "type")).containsExactly("ISSUE");
    }

    @Test
    void 원장_창고_필터() throws Exception {
        openStock(mvc, owner.token(), bean, store1, "5");
        openStock(mvc, owner.token(), bean, store2, "5");
        JsonNode page = getJson(mvc, owner.token(), "/api/stocks/" + bean + "/ledger?warehouseId=" + store2, 200);
        assertThat(rows(page, "warehouseName")).containsExactly("2호점");
    }

    @Test
    void 원장_기간_필터는_to_당일_포함() throws Exception {
        openStock(mvc, owner.token(), bean, store1, "5");
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        String base = "/api/stocks/" + bean + "/ledger";

        assertThat(getJson(mvc, owner.token(), base + "?from=" + today + "&to=" + today, 200)
                .get("totalElements").asLong()).isEqualTo(1);
        assertThat(getJson(mvc, owner.token(), base + "?to=" + today.minusDays(1), 200)
                .get("totalElements").asLong()).isZero();
        assertThat(getJson(mvc, owner.token(), base + "?from=" + today.plusDays(1), 200)
                .get("totalElements").asLong()).isZero();
    }

    @Test
    void 정정된_행은_reversed_true() throws Exception {
        openStock(mvc, owner.token(), bean, store1, "5");
        long issued = issue(owner.token(), bean, store1, "1").get("ledgerId").asLong();
        postWithKey(mvc, owner.token(), "/api/ledger/" + issued + "/reverse", Map.of(), newKey(), 201);

        JsonNode content = getJson(mvc, owner.token(), "/api/stocks/" + bean + "/ledger", 200).get("content");
        assertThat(content.get(0).get("reversalOf").asLong()).isEqualTo(issued);
        assertThat(content.get(0).get("reversed").asBoolean()).isFalse();
        assertThat(content.get(1).get("id").asLong()).isEqualTo(issued);
        assertThat(content.get(1).get("reversed").asBoolean()).isTrue();
    }

    @Test
    void 다른_매장_품목_원장은_404() throws Exception {
        Owner other = signup(mvc);
        assertThat(getJson(mvc, other.token(), "/api/stocks/" + bean + "/ledger", 404).get("code").asText())
                .isEqualTo("ITEM_NOT_FOUND");
    }
}
