package com.stockledger.domain.item;

import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createMember;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.patchJson;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class ItemIntegrationTest {

    @Autowired MockMvc mvc;

    @Test
    void 등록_후_단건_조회와_수정() throws Exception {
        Owner owner = signup(mvc);
        JsonNode created = postJson(mvc, owner.token(), "/api/items",
                Map.of("sku", "BEAN-001", "name", "원두", "unit", "kg", "category", "원두"), 201);
        long id = created.get("id").asLong();
        assertThat(created.get("active").asBoolean()).isTrue();

        JsonNode updated = patchJson(mvc, owner.token(), "/api/items/" + id, Map.of("name", "에티오피아 원두"), 200);
        assertThat(updated.get("name").asText()).isEqualTo("에티오피아 원두");
        assertThat(updated.get("unit").asText()).isEqualTo("kg");
        assertThat(getJson(mvc, owner.token(), "/api/items/" + id, 200).get("sku").asText()).isEqualTo("BEAN-001");
    }

    @Test
    void sku_중복_409_다른매장은_허용() throws Exception {
        Owner a = signup(mvc);
        Owner b = signup(mvc);
        createItem(mvc, a.token(), "BEAN-001", "원두");

        JsonNode dup = postJson(mvc, a.token(), "/api/items", Map.of("sku", "BEAN-001", "name", "x", "unit", "kg"), 409);
        assertThat(dup.get("code").asText()).isEqualTo("DUPLICATE_SKU");
        createItem(mvc, b.token(), "BEAN-001", "원두");
    }

    @Test
    void staff_등록은_403_조회는_200() throws Exception {
        Owner owner = signup(mvc);
        Long id = createItem(mvc, owner.token(), "BEAN-001", "원두");
        String staff = createMember(mvc, owner.token(), "STAFF");

        postJson(mvc, staff, "/api/items", Map.of("sku", "X", "name", "x", "unit", "kg"), 403);
        patchJson(mvc, staff, "/api/items/" + id, Map.of("name", "y"), 403);
        getJson(mvc, staff, "/api/items/" + id, 200);
        getJson(mvc, staff, "/api/items", 200);
    }

    @Test
    void 다른_매장_품목_조회_수정은_404() throws Exception {
        Owner a = signup(mvc);
        Owner b = signup(mvc);
        Long idOfA = createItem(mvc, a.token(), "BEAN-001", "원두");

        assertThat(getJson(mvc, b.token(), "/api/items/" + idOfA, 404).get("code").asText()).isEqualTo("ITEM_NOT_FOUND");
        patchJson(mvc, b.token(), "/api/items/" + idOfA, Map.of("name", "탈취"), 404);
    }

    @Test
    void size_101이면_100으로_제한() throws Exception {
        Owner owner = signup(mvc);
        assertThat(getJson(mvc, owner.token(), "/api/items?size=101", 200).get("size").asInt()).isEqualTo(100);
    }

    @Test
    void 분류는_빈_값이면_지우고_안_보내면_유지() throws Exception {
        Owner owner = signup(mvc);
        long id = postJson(mvc, owner.token(), "/api/items",
                Map.of("sku", "S1", "name", "원두", "unit", "kg", "category", "재료"), 201).get("id").asLong();
        String url = "/api/items/" + id;

        assertThat(patchJson(mvc, owner.token(), url, Map.of("name", "원두 A"), 200).get("category").asText())
                .isEqualTo("재료");
        assertThat(patchJson(mvc, owner.token(), url, Map.of("category", " 음료 "), 200).get("category").asText())
                .isEqualTo("음료");
        assertThat(patchJson(mvc, owner.token(), url, Map.of("category", ""), 200).get("category").isNull()).isTrue();
        patchJson(mvc, owner.token(), url, Map.of("category", "재료"), 200);
        assertThat(patchJson(mvc, owner.token(), url, Map.of("category", "  "), 200).get("category").isNull()).isTrue();
        assertThat(getJson(mvc, owner.token(), url, 200).get("category").isNull()).isTrue();
    }

    @Test
    void 필수값_누락은_400() throws Exception {
        Owner owner = signup(mvc);
        JsonNode res = postJson(mvc, owner.token(), "/api/items", Map.of("sku", "", "name", "x"), 400);
        assertThat(res.get("message").asText()).contains("sku", "unit");
    }
}
