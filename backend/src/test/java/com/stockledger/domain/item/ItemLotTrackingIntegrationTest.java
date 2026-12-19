package com.stockledger.domain.item;

import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.openStock;
import static com.stockledger.support.TestFixtures.patchJson;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class ItemLotTrackingIntegrationTest {

    @Autowired MockMvc mvc;

    Owner owner;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
    }

    @Test
    void 생성할_때_유통기한_관리_켜기() throws Exception {
        JsonNode res = postJson(mvc, owner.token(), "/api/items",
                Map.of("sku", "MILK", "name", "우유", "unit", "팩", "lotTracked", true), 201);
        assertThat(res.get("lotTracked").asBoolean()).isTrue();
    }

    @Test
    void 기본값은_관리_안_함() throws Exception {
        JsonNode res = postJson(mvc, owner.token(), "/api/items",
                Map.of("sku", "CUP", "name", "컵", "unit", "개"), 201);
        assertThat(res.get("lotTracked").asBoolean()).isFalse();
    }

    @Test
    void 재고_없으면_표시_바꾸기_가능() throws Exception {
        long id = createItem(mvc, owner.token(), "MILK", "우유");
        JsonNode res = patchJson(mvc, owner.token(), "/api/items/" + id, Map.of("lotTracked", true), 200);
        assertThat(res.get("lotTracked").asBoolean()).isTrue();
    }

    @Test
    void 재고_있으면_표시_바꾸기_409() throws Exception {
        long id = createItem(mvc, owner.token(), "MILK", "우유");
        long wh = createWarehouse(mvc, owner.token(), "1호점");
        openStock(mvc, owner.token(), id, wh, "3");
        JsonNode res = patchJson(mvc, owner.token(), "/api/items/" + id, Map.of("lotTracked", true), 409);
        assertThat(res.get("code").asText()).isEqualTo("LOT_TRACKING_LOCKED");
    }

    @Test
    void 이름만_바꾸면_재고_있어도_됨() throws Exception {
        long id = createItem(mvc, owner.token(), "MILK", "우유");
        long wh = createWarehouse(mvc, owner.token(), "1호점");
        openStock(mvc, owner.token(), id, wh, "3");
        patchJson(mvc, owner.token(), "/api/items/" + id, Map.of("name", "저지방 우유", "lotTracked", false), 200);
    }
}
