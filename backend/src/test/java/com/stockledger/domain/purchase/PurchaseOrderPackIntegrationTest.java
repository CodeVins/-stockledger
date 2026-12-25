package com.stockledger.domain.purchase;

import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createPackItem;
import static com.stockledger.support.TestFixtures.createSupplier;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.patchJson;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.postWithKey;
import static com.stockledger.support.TestFixtures.putJson;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** 발주 줄의 묶음: 품목에서 복사, 옛 크기로 주문 금지, 확정 뒤에는 품목이 바뀌어도 그대로. 우유 1박스 = 12개. */
@IntegrationTest
class PurchaseOrderPackIntegrationTest {

    @Autowired MockMvc mvc;

    Owner owner;
    long supplierId;
    long warehouseId;
    long milk;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        supplierId = createSupplier(mvc, owner.token(), "서울유업");
        warehouseId = createWarehouse(mvc, owner.token(), "본점");
        milk = createPackItem(mvc, owner.token(), "MILK", "우유", "박스", "12");
    }

    @Test
    void 묶음으로_주문하면_묶음과_단가가_줄에_남는다() throws Exception {
        JsonNode created = create(Map.of("itemId", milk, "qty", 24, "packSize", 12, "unitPrice", 30000), 201);
        JsonNode l = detail(created.get("id").asLong()).get("lines").get(0);
        assertThat(l.get("orderedQty").decimalValue()).isEqualByComparingTo("24");
        assertThat(l.get("packName").asText()).isEqualTo("박스");
        assertThat(l.get("packSize").decimalValue()).isEqualByComparingTo("12");
        assertThat(l.get("unitPrice").decimalValue()).isEqualByComparingTo("30000");
    }

    @Test
    void packSize가_없으면_낱개_주문() throws Exception {
        long id = createId(Map.of("itemId", milk, "qty", 5));
        assertUnpacked(detail(id).get("lines").get(0));
        confirm(id, 200);
    }

    @Test
    void 배수가_아니면_400() throws Exception {
        assertCode(create(Map.of("itemId", milk, "qty", 25, "packSize", 12), 400), "INVALID_INPUT");
    }

    @Test
    void 화면이_본_크기가_현재와_다르면_409() throws Exception {
        long cup = createItem(mvc, owner.token(), "CUP", "컵");
        assertCode(create(Map.of("itemId", milk, "qty", 20, "packSize", 20), 409), "PACK_CHANGED");
        assertCode(create(Map.of("itemId", cup, "qty", 12, "packSize", 12), 409), "PACK_CHANGED");
        long id = createId(Map.of("itemId", milk, "qty", 24, "packSize", 12));
        assertCode(replace(id, Map.of("itemId", milk, "qty", 20, "packSize", 20), 409), "PACK_CHANGED");
        assertCode(replace(id, Map.of("itemId", cup, "qty", 12, "packSize", 12), 409), "PACK_CHANGED");
    }

    @Test
    void 초안을_쓴_뒤_크기가_바뀌면_확정_409() throws Exception {
        long id = createId(Map.of("itemId", milk, "qty", 24, "packSize", 12));
        changePack("박스", 20);
        assertCode(confirm(id, 409), "PACK_CHANGED");
        assertThat(detail(id).get("status").asText()).isEqualTo("DRAFT");

        JsonNode l = replace(id, Map.of("itemId", milk, "qty", 20, "packSize", 20), 200).get("lines").get(0);
        assertThat(l.get("packSize").decimalValue()).isEqualByComparingTo("20");
        confirm(id, 200);
    }

    @Test
    void 초안을_쓴_뒤_묶음을_지우면_확정_409() throws Exception {
        long id = createId(Map.of("itemId", milk, "qty", 24, "packSize", 12));
        changePack("", null);
        assertCode(confirm(id, 409), "PACK_CHANGED");
    }

    @Test
    void 확정한_뒤_크기를_바꿔도_발주서와_입고는_그대로() throws Exception {
        long id = createId(Map.of("itemId", milk, "qty", 24, "packSize", 12, "unitPrice", 30000));
        confirm(id, 200);
        changePack("상자", 20);

        JsonNode l = detail(id).get("lines").get(0);
        assertThat(l.get("packName").asText()).isEqualTo("박스");
        assertThat(l.get("packSize").decimalValue()).isEqualByComparingTo("12");
        postWithKey(mvc, owner.token(), "/api/purchase-orders/" + id + "/receipts",
                Map.of("lines", List.of(Map.of("lineId", l.get("lineId").asLong(), "qty", 23))), newKey(), 201);

        JsonNode after = detail(id);
        assertThat(after.get("status").asText()).isEqualTo("PARTIALLY_RECEIVED");
        assertThat(after.get("lines").get(0).get("remaining").decimalValue()).isEqualByComparingTo("1");
        JsonNode ledger = getJson(mvc, owner.token(), "/api/stocks/" + milk + "/ledger", 200).get("content").get(0);
        assertThat(ledger.get("type").asText()).isEqualTo("RECEIPT");
        assertThat(ledger.get("qty").decimalValue()).isEqualByComparingTo("23");
    }

    @Test
    void 줄_수정에서_묶음을_낱개로_바꾼다() throws Exception {
        long id = createId(Map.of("itemId", milk, "qty", 24, "packSize", 12));
        long lineId = detail(id).get("lines").get(0).get("lineId").asLong();
        JsonNode l = replace(id, Map.of("itemId", milk, "qty", 5), 200).get("lines").get(0);
        assertThat(l.get("lineId").asLong()).isEqualTo(lineId);
        assertUnpacked(l);
    }

    private JsonNode create(Map<String, Object> line, int status) throws Exception {
        return postJson(mvc, owner.token(), "/api/purchase-orders",
                Map.of("supplierId", supplierId, "warehouseId", warehouseId, "lines", List.of(line)), status);
    }

    private long createId(Map<String, Object> line) throws Exception {
        return create(line, 201).get("id").asLong();
    }

    private JsonNode replace(long id, Map<String, Object> line, int status) throws Exception {
        return putJson(mvc, owner.token(), "/api/purchase-orders/" + id + "/lines",
                Map.of("lines", List.of(line)), status);
    }

    private JsonNode confirm(long id, int status) throws Exception {
        return postJson(mvc, owner.token(), "/api/purchase-orders/" + id + "/confirm", Map.of(), status);
    }

    private JsonNode detail(long id) throws Exception {
        return getJson(mvc, owner.token(), "/api/purchase-orders/" + id, 200);
    }

    private void changePack(String name, Integer size) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("packName", name);
        body.put("packSize", size);
        patchJson(mvc, owner.token(), "/api/items/" + milk, body, 200);
    }

    private static void assertCode(JsonNode res, String code) {
        assertThat(res.get("code").asText()).isEqualTo(code);
    }

    private static void assertUnpacked(JsonNode line) {
        assertThat(line.has("packName")).isTrue();
        assertThat(line.get("packName").isNull()).isTrue();
        assertThat(line.get("packSize").isNull()).isTrue();
    }
}
