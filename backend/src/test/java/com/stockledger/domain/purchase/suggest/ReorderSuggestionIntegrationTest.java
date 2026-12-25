package com.stockledger.domain.purchase.suggest;

import static com.stockledger.support.TestFixtures.JSON;
import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createMember;
import static com.stockledger.support.TestFixtures.createPackItem;
import static com.stockledger.support.TestFixtures.createSupplier;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.openStock;
import static com.stockledger.support.TestFixtures.patchJson;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.postWithKey;
import static com.stockledger.support.TestFixtures.putJson;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 원장 occurred_at은 바꿀 수 없으므로(추가 전용) "지금"을 미래로 옮겨 기간을 만든다:
 * now = 실제 시각 + N일 → 첫 기록이 N일 전.
 * 기본: 공급처 리드타임 2일, 안전재고 5, 초기재고 28, 출고 21 → 가용 7.
 */
@IntegrationTest
class ReorderSuggestionIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ReorderSuggestionService suggestionService;

    Owner owner;
    long wh;
    long supplier;
    long bean;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        wh = createWarehouse(mvc, owner.token(), "본점");
        supplier = createSupplier(mvc, owner.token(), "원두상회");
        bean = createItem(mvc, owner.token(), "BEAN", "원두");
        putJson(mvc, owner.token(), "/api/items/" + bean + "/policies/" + wh,
                Map.of("supplierId", supplier, "safetyStock", 5, "reorderQty", 10), 200);
        openStock(mvc, owner.token(), bean, wh, "28");
        issue(bean, "21");
    }

    @Test
    void 최근_사용량과_리드타임으로_권장_수량() {
        ReorderSuggestion s = suggest(supplier, 14);
        assertThat(s.days()).isEqualTo(14);
        assertThat(s.dailyUsage()).isEqualByComparingTo("1.5");
        assertThat(s.leadTimeDays()).isEqualTo(2);
        assertThat(s.safetyStock()).isEqualByComparingTo("5");
        assertThat(s.available()).isEqualByComparingTo("7");
        // 올림(1.5 × (2 + 7) + 5 − 7) = 올림(11.5) = 12
        assertThat(s.suggestedQty()).isEqualByComparingTo("12");
    }

    @Test
    void 기록이_7일보다_짧으면_7일로_나눈다() {
        ReorderSuggestion s = suggest(supplier, 2);
        assertThat(s.days()).isEqualTo(7);
        assertThat(s.dailyUsage()).isEqualByComparingTo("3");
        // 올림(3 × 9 + 5 − 7) = 25
        assertThat(s.suggestedQty()).isEqualByComparingTo("25");
    }

    @Test
    void 기간_28일이_지난_사용량은_빠진다() {
        ReorderSuggestion s = suggest(supplier, 40);
        assertThat(s.days()).isEqualTo(28);
        assertThat(s.suggestedQty()).isNull();
    }

    @Test
    void 정정된_출고는_사용량에서_상계된다() throws Exception {
        long milk = createItem(mvc, owner.token(), "MILK", "우유");
        openStock(mvc, owner.token(), milk, wh, "10");
        long ledgerId = issue(milk, "4").get("ledgerId").asLong();
        postWithKey(mvc, owner.token(), "/api/ledger/" + ledgerId + "/reverse", Map.of(), newKey(), 201);
        ReorderSuggestion s = suggestionService.suggest(owner.storeId(), wh, supplier, List.of(milk),
                Instant.now().plus(Duration.ofDays(10))).get(0);
        assertThat(s.dailyUsage()).isEqualByComparingTo("0");
        assertThat(s.suggestedQty()).isNull();
    }

    @Test
    void DRAFT는_빼고_ORDERED_남은_수량은_뺀다() throws Exception {
        po(10, false);
        po(4, true);
        ReorderSuggestion s = suggest(supplier, 14);
        assertThat(s.onOrder()).isEqualByComparingTo("4");
        assertThat(s.suggestedQty()).isEqualByComparingTo("8"); // 올림(13.5 + 5 − 7 − 4)
    }

    @Test
    void 공급처_없으면_정책_공급처_리드타임_그것도_없으면_0() throws Exception {
        assertThat(suggest(null, 14).leadTimeDays()).isEqualTo(2);
        long cup = createItem(mvc, owner.token(), "CUP", "컵");
        openStock(mvc, owner.token(), cup, wh, "10");
        issue(cup, "7");
        ReorderSuggestion s = suggestionService.suggest(owner.storeId(), wh, null, List.of(cup),
                Instant.now().plus(Duration.ofDays(7))).get(0);
        assertThat(s.leadTimeDays()).isZero();
        assertThat(s.safetyStock()).isEqualByComparingTo("0");
        assertThat(s.suggestedQty()).isEqualByComparingTo("4"); // 올림(1 × 7 + 0 − 3)
    }

    @Test
    void 묶음이_있으면_묶음_배수로_올린다() throws Exception {
        patchJson(mvc, owner.token(), "/api/items/" + bean, Map.of("packName", "봉", "packSize", 10), 200);
        JsonNode s = json(suggest(supplier, 14));
        assertThat(s.get("suggestedQty").decimalValue()).isEqualByComparingTo("20"); // 부족 11.5 → 10의 배수
        assertThat(s.path("packName").asText()).isEqualTo("봉");
        assertThat(s.path("packSize").decimalValue()).isEqualByComparingTo("10");
    }

    @Test
    void 소수_묶음은_낱개_올림을_거치지_않는다() throws Exception {
        patchJson(mvc, owner.token(), "/api/items/" + bean, Map.of("packName", "봉", "packSize", "0.5"), 200);
        assertThat(suggest(supplier, 14).suggestedQty()).isEqualByComparingTo("11.5");
    }

    @Test
    void 부족이_없으면_묶음이_있어도_0() throws Exception {
        long cola = createPackItem(mvc, owner.token(), "COLA", "콜라", "박스", "24");
        openStock(mvc, owner.token(), cola, wh, "100");
        issue(cola, "1");
        assertThat(suggestionService.suggest(owner.storeId(), wh, supplier, List.of(cola),
                Instant.now().plus(Duration.ofDays(14))).get(0).suggestedQty()).isEqualByComparingTo("0");
    }

    @Test
    void API는_요청한_품목_순서로_돌려주고_직원은_403_다른_매장_품목은_404() throws Exception {
        long milk = createItem(mvc, owner.token(), "MILK", "우유");
        JsonNode res = getJson(mvc, owner.token(), "/api/purchase-orders/suggestions?warehouseId=" + wh
                + "&supplierId=" + supplier + "&itemIds=" + milk + "," + bean, 200);
        assertThat(res.get(0).get("itemId").asLong()).isEqualTo(milk);
        assertThat(res.get(0).get("suggestedQty").isNull()).isTrue();
        assertThat(res.get(1).get("itemId").asLong()).isEqualTo(bean);

        String staff = createMember(mvc, owner.token(), "STAFF");
        getJson(mvc, staff, "/api/purchase-orders/suggestions?warehouseId=" + wh + "&itemIds=" + bean, 403);
        long otherItem = createItem(mvc, signup(mvc).token(), "X", "남의 품목");
        getJson(mvc, owner.token(), "/api/purchase-orders/suggestions?warehouseId=" + wh + "&itemIds=" + otherItem,
                404);
    }

    private ReorderSuggestion suggest(Long supplierId, int daysLater) {
        return suggestionService.suggest(owner.storeId(), wh, supplierId, List.of(bean),
                Instant.now().plus(Duration.ofDays(daysLater))).get(0);
    }

    private static JsonNode json(ReorderSuggestion s) {
        return JSON.valueToTree(s);
    }

    private JsonNode issue(long itemId, String qty) throws Exception {
        return postWithKey(mvc, owner.token(), "/api/issues", Map.of("itemId", itemId, "warehouseId", wh,
                "qty", new BigDecimal(qty), "purpose", "SALE"), newKey(), 201);
    }

    private void po(int qty, boolean confirm) throws Exception {
        long id = postJson(mvc, owner.token(), "/api/purchase-orders", Map.of("supplierId", supplier,
                "warehouseId", wh, "lines", List.of(Map.of("itemId", bean, "qty", qty))), 201).get("id").asLong();
        if (confirm) {
            postJson(mvc, owner.token(), "/api/purchase-orders/" + id + "/confirm", Map.of(), 200);
        }
    }
}
