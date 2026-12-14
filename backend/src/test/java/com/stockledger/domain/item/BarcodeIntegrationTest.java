package com.stockledger.domain.item;

import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.openStock;
import static com.stockledger.support.TestFixtures.patchJson;
import static com.stockledger.support.TestFixtures.postJson;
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

@IntegrationTest
class BarcodeIntegrationTest {

    @Autowired MockMvc mvc;

    Owner owner;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
    }

    @Test
    void 바코드로_품목과_현재고를_찾는다() throws Exception {
        long wh = createWarehouse(mvc, owner.token(), "본점");
        long bean = create(owner.token(), "BEAN", "원두", "8801234567890", 201).get("id").asLong();
        create(owner.token(), "MILK", "우유", null, 201);
        openStock(mvc, owner.token(), bean, wh, "3");

        JsonNode items = getJson(mvc, owner.token(), "/api/items?keyword=8801234567890", 200).get("content");
        assertThat(items).hasSize(1);
        assertThat(items.get(0).get("barcode").asText()).isEqualTo("8801234567890");
        assertThat(getJson(mvc, owner.token(), "/api/stocks?keyword=8801234567890", 200).get("content"))
                .hasSize(1);
        // 바코드는 부분 문자열로는 찾지 않는다(숫자 몇 자리로 엉뚱한 품목이 잡히지 않게)
        assertThat(getJson(mvc, owner.token(), "/api/items?keyword=880123", 200).get("content")).isEmpty();
    }

    @Test
    void 같은_매장_바코드_중복은_409_다른_매장은_허용() throws Exception {
        create(owner.token(), "A", "가", "111", 201);
        assertThat(create(owner.token(), "B", "나", "111", 409).get("code").asText()).isEqualTo("DUPLICATE_BARCODE");
        long c = create(owner.token(), "C", "다", null, 201).get("id").asLong();
        assertThat(patchJson(mvc, owner.token(), "/api/items/" + c, Map.of("barcode", "111"), 409)
                .get("code").asText()).isEqualTo("DUPLICATE_BARCODE");
        create(signup(mvc).token(), "A", "가", "111", 201);
    }

    @Test
    void 수정에서_빈_문자열은_바코드를_지우고_null은_유지() throws Exception {
        long id = create(owner.token(), "A", "가", "111", 201).get("id").asLong();
        assertThat(patchJson(mvc, owner.token(), "/api/items/" + id, Map.of("name", "가2"), 200)
                .get("barcode").asText()).isEqualTo("111");
        assertThat(patchJson(mvc, owner.token(), "/api/items/" + id, Map.of("barcode", ""), 200)
                .get("barcode").isNull()).isTrue();
        // 지운 바코드는 다른 품목이 쓸 수 있다
        create(owner.token(), "B", "나", "111", 201);
    }

    private JsonNode create(String token, String sku, String name, String barcode, int status) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("sku", sku, "name", name, "unit", "개"));
        if (barcode != null) {
            body.put("barcode", barcode);
        }
        return postJson(mvc, token, "/api/items", body, status);
    }
}
