package com.stockledger.domain.stock;

import static com.stockledger.domain.stock.LotTestSupport.TODAY;
import static com.stockledger.domain.stock.LotTestSupport.createLotItem;
import static com.stockledger.domain.stock.LotTestSupport.returnIn;
import static com.stockledger.support.TestFixtures.createSupplier;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.openStock;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.putJson;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class StockFilterSortIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    private long item(Owner o, String sku, String name, String category) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("sku", sku, "name", name, "unit", "개"));
        if (category != null) body.put("category", category);
        return postJson(mvc, o.token(), "/api/items", body, 201).get("id").asLong();
    }

    private long stocked(Owner o, long wh, String sku, String name, String category, String qty) throws Exception {
        long id = item(o, sku, name, category);
        openStock(mvc, o.token(), id, wh, qty);
        return id;
    }

    private void policy(Owner o, long itemId, long wh, long sup, String safety) throws Exception {
        putJson(mvc, o.token(), "/api/items/" + itemId + "/policies/" + wh,
                Map.of("supplierId", sup, "safetyStock", safety, "reorderQty", "1"), 200);
    }

    private List<String> names(Owner o, String query) throws Exception {
        List<String> out = new ArrayList<>();
        getJson(mvc, o.token(), "/api/stocks?" + query, 200).get("content").forEach(r -> out.add(r.get("itemName").asText()));
        return out;
    }

    /** 원두A(원두), 원두B(" 원두 " — 예전 데이터처럼 직접 넣음), 우유(유제품), 컵(분류 없음). */
    private Owner categoryData() throws Exception {
        Owner o = signup(mvc);
        long wh = createWarehouse(mvc, o.token(), "1호점");
        stocked(o, wh, "A", "원두A", "원두", "1");
        long b = stocked(o, wh, "B", "원두B", "원두", "1");
        jdbc.update("UPDATE item SET category = ' 원두 ' WHERE id = ?", b);
        stocked(o, wh, "M", "우유", "유제품", "1");
        stocked(o, wh, "C", "컵", null, "1");
        return o;
    }

    @Test
    void 분류로_거르기_공백_차이_묶음() throws Exception {
        Owner o = categoryData();
        assertThat(names(o, "category=원두")).containsExactly("원두A", "원두B");
        assertThat(names(o, "uncategorized=true")).containsExactly("컵");
        JsonNode err = getJson(mvc, o.token(), "/api/stocks?category=원두&uncategorized=true", 400);
        assertThat(err.get("code").asText()).isEqualTo("INVALID_INPUT");
    }

    @Test
    void 정렬_NAME_기본() throws Exception {
        Owner o = signup(mvc);
        long wh = createWarehouse(mvc, o.token(), "1호점");
        stocked(o, wh, "S1", "다", null, "1");
        stocked(o, wh, "S2", "가", null, "1");
        stocked(o, wh, "S3", "나", null, "1");
        assertThat(names(o, "")).containsExactly("가", "나", "다");
    }

    @Test
    void 정렬_SHORTAGE_비율순_정책없음과_0은_뒤() throws Exception {
        Owner o = signup(mvc);
        long wh = createWarehouse(mvc, o.token(), "1호점");
        long sup = createSupplier(mvc, o.token(), "공급");
        long a = stocked(o, wh, "A", "A품목", null, "5");
        long b = stocked(o, wh, "B", "B품목", null, "1");
        stocked(o, wh, "C", "C품목", null, "1");
        long d = stocked(o, wh, "D", "D품목", null, "1");
        policy(o, a, wh, sup, "10");
        policy(o, b, wh, sup, "10");
        policy(o, d, wh, sup, "0");
        assertThat(names(o, "sort=SHORTAGE")).containsExactly("B품목", "A품목", "C품목", "D품목");
    }

    @Test
    void 정렬_AVAILABLE() throws Exception {
        Owner o = signup(mvc);
        long wh = createWarehouse(mvc, o.token(), "1호점");
        stocked(o, wh, "X", "셋", null, "3");
        stocked(o, wh, "Y", "하나", null, "1");
        stocked(o, wh, "Z", "둘", null, "2");
        assertThat(names(o, "sort=AVAILABLE")).containsExactly("하나", "둘", "셋");
    }

    @Test
    void 정렬_EXPIRY_날짜없음_뒤() throws Exception {
        Owner o = signup(mvc);
        long wh = createWarehouse(mvc, o.token(), "1호점");
        long late = createLotItem(mvc, o.token(), "L1", "가나중");
        long past = createLotItem(mvc, o.token(), "L2", "나지남");
        returnIn(mvc, o.token(), late, wh, "1", TODAY.plusDays(10));
        returnIn(mvc, o.token(), past, wh, "1", TODAY.minusDays(1));
        stocked(o, wh, "N", "가비관리", null, "1");
        assertThat(names(o, "sort=EXPIRY")).containsExactly("나지남", "가나중", "가비관리");
    }

    @Test
    void 정렬_SKU() throws Exception {
        Owner o = signup(mvc);
        long wh = createWarehouse(mvc, o.token(), "1호점");
        stocked(o, wh, "B-2", "가", null, "1");
        stocked(o, wh, "A-1", "나", null, "1");
        assertThat(names(o, "sort=SKU")).containsExactly("나", "가");
    }

    @Test
    void 페이지_경계_겹침_빠짐_없음() throws Exception {
        Owner o = signup(mvc);
        long wh = createWarehouse(mvc, o.token(), "1호점");
        for (int i = 0; i < 7; i++) {
            stocked(o, wh, "P" + i, "같은이름", null, "1");
        }
        Set<Long> seen = new HashSet<>();
        int rows = 0;
        for (int page = 0; page < 3; page++) {
            for (JsonNode r : getJson(mvc, o.token(), "/api/stocks?sort=AVAILABLE&size=3&page=" + page, 200).get("content")) {
                seen.add(r.get("itemId").asLong());
                rows++;
            }
        }
        assertThat(rows).isEqualTo(7);
        assertThat(seen).hasSize(7);
    }

    private List<String> chips(Owner o, String query) throws Exception {
        List<String> out = new ArrayList<>();
        getJson(mvc, o.token(), "/api/stocks/categories?" + query, 200)
                .forEach(c -> out.add((c.get("category").isNull() ? "null" : c.get("category").asText()) + ":" + c.get("count").asLong()));
        return out;
    }

    @Test
    void 분류_칩_숫자_공백묶음_null_맨뒤() throws Exception {
        Owner o = categoryData();
        assertThat(chips(o, "")).containsExactly("원두:2", "유제품:1", "null:1");
        assertThat(getJson(mvc, o.token(), "/api/stocks", 200).get("totalElements").asLong()).isEqualTo(4);
    }

    @Test
    void 분류_칩은_창고와_미달_조건을_따름() throws Exception {
        Owner o = signup(mvc);
        long w1 = createWarehouse(mvc, o.token(), "1호점");
        long w2 = createWarehouse(mvc, o.token(), "창고");
        long sup = createSupplier(mvc, o.token(), "공급");
        long a = stocked(o, w1, "A", "원두A", "원두", "1");
        stocked(o, w1, "B", "원두B", "원두", "5");
        openStock(mvc, o.token(), a, w2, "1");
        policy(o, a, w1, sup, "10");

        assertThat(chips(o, "")).containsExactly("원두:3");
        assertThat(chips(o, "warehouseId=" + w1)).containsExactly("원두:2");
        assertThat(chips(o, "belowSafety=true")).containsExactly("원두:1");
    }

    @Test
    void 다른_매장_분류_안_섞임() throws Exception {
        Owner a = signup(mvc);
        Owner b = signup(mvc);
        stocked(b, createWarehouse(mvc, b.token(), "B점"), "X", "원두X", "원두", "1");
        stocked(a, createWarehouse(mvc, a.token(), "A점"), "Y", "우유Y", "유제품", "1");
        assertThat(chips(a, "")).containsExactly("유제품:1");
    }

    @Test
    void 모르는_정렬값_400() throws Exception {
        Owner o = signup(mvc);
        getJson(mvc, o.token(), "/api/stocks?sort=PRICE", 400);
    }
}
