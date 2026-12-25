package com.stockledger.domain.item;

import static com.stockledger.support.TestFixtures.createPackItem;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.openStock;
import static com.stockledger.support.TestFixtures.patchJson;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.putJson;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** 품목 묶음(1박스 = 24개): 등록·유지·변경·지우기와, 세는 화면이 쓰는 조회 응답. */
@IntegrationTest
class ItemPackIntegrationTest {

    @Autowired MockMvc mvc;

    Owner owner;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
    }

    @Test
    void 묶음을_등록하면_품목_현재고_실사에_나온다() throws Exception {
        long cola = createPackItem(mvc, owner.token(), "COLA", "콜라", "박스", "24");
        long wh = createWarehouse(mvc, owner.token(), "본점");
        openStock(mvc, owner.token(), cola, wh, "5");

        assertPack(getJson(mvc, owner.token(), "/api/items/" + cola, 200), "박스", "24");
        assertPack(getJson(mvc, owner.token(), "/api/items", 200).get("content").get(0), "박스", "24");
        assertPack(getJson(mvc, owner.token(), "/api/stocks?warehouseId=" + wh, 200).get("content").get(0),
                "박스", "24");
        assertPack(getJson(mvc, owner.token(), "/api/stocks/recent-items?warehouseId=" + wh, 200).get(0),
                "박스", "24");
        long count = postJson(mvc, owner.token(), "/api/stock-counts", Map.of("warehouseId", wh), 201)
                .get("id").asLong();
        assertPack(putJson(mvc, owner.token(), "/api/stock-counts/" + count + "/lines/" + cola,
                Map.of("countedQty", 5), 200).get("lines").get(0), "박스", "24");
    }

    @Test
    void 생성_응답에_묶음() throws Exception {
        assertPack(create(Map.of("packName", " 박스 ", "packSize", "24"), 201), "박스", "24");
    }

    @Test
    void 이름이나_크기_하나만_오면_400() throws Exception {
        assertInvalid(create(Map.of("packName", "박스"), 400));
        assertInvalid(create(Map.of("packName", " ", "packSize", 24), 400));
        assertInvalid(create(Map.of("packSize", 24), 400));
        long id = packItem();
        assertInvalid(patch(id, Map.of("packName", "상자"), 400));
        assertInvalid(patch(id, Map.of("packSize", 20), 400));
        assertPack(getJson(mvc, owner.token(), "/api/items/" + id, 200), "박스", "24");
    }

    @Test
    void 크기가_0이거나_소수_4자리면_400() throws Exception {
        assertInvalid(create(Map.of("packName", "박스", "packSize", "0"), 400));
        assertInvalid(create(Map.of("packName", "박스", "packSize", "1.2345"), 400));
        assertInvalid(create(Map.of("packName", "박스", "packSize", "1000000"), 400));
    }

    @Test
    void 묶음을_안_보낸_수정은_묶음을_유지() throws Exception {
        assertPack(patch(packItem(), Map.of("name", "새 이름"), 200), "박스", "24");
    }

    @Test
    void 빈_이름이면_묶음을_지운다() throws Exception {
        JsonNode res = patch(packItem(), Map.of("packName", ""), 200);
        assertThat(res.get("packName").isNull()).isTrue();
        assertThat(res.get("packSize").isNull()).isTrue();
    }

    @Test
    void 빈_이름과_크기를_같이_보내면_400() throws Exception {
        assertInvalid(patch(packItem(), Map.of("packName", "", "packSize", 24), 400));
    }

    @Test
    void 크기를_바꾼다() throws Exception {
        assertPack(patch(packItem(), Map.of("packName", "박스", "packSize", 20), 200), "박스", "20");
    }

    private long packItem() throws Exception {
        return createPackItem(mvc, owner.token(), "COLA", "콜라", "박스", "24");
    }

    private JsonNode create(Map<String, Object> pack, int status) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("sku", "S1", "name", "콜라", "unit", "개"));
        body.putAll(pack);
        return postJson(mvc, owner.token(), "/api/items", body, status);
    }

    private JsonNode patch(long id, Map<String, Object> body, int status) throws Exception {
        return patchJson(mvc, owner.token(), "/api/items/" + id, body, status);
    }

    private static void assertInvalid(JsonNode res) {
        assertThat(res.get("code").asText()).isEqualTo("INVALID_INPUT");
    }

    private static void assertPack(JsonNode n, String name, String size) {
        assertThat(n.path("packName").asText()).isEqualTo(name);
        assertThat(n.path("packSize").decimalValue()).isEqualByComparingTo(size);
    }
}
