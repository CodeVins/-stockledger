package com.stockledger.domain.item;

import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.getJson;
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
class ItemSearchTest {

    @Autowired MockMvc mvc;

    Owner owner;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        item("BEAN-001", "에티오피아 원두", "원두");
        item("BEAN-002", "콜롬비아 원두", "원두");
        item("MILK-001", "서울우유 1L", "유제품");
        Long cup = item("CUP-001", "종이컵 12oz", "소모품");
        patchJson(mvc, owner.token(), "/api/items/" + cup, Map.of("active", false), 200);
    }

    private Long item(String sku, String name, String category) throws Exception {
        return postJson(mvc, owner.token(), "/api/items",
                Map.of("sku", sku, "name", name, "unit", "ea", "category", category), 201).get("id").asLong();
    }

    private JsonNode search(String query) throws Exception {
        return getJson(mvc, owner.token(), "/api/items" + query, 200);
    }

    private java.util.List<String> skus(JsonNode page) {
        return page.get("content").findValuesAsText("sku");
    }

    @Test
    void 조건_없으면_전부_id순() throws Exception {
        assertThat(skus(search(""))).containsExactly("BEAN-001", "BEAN-002", "MILK-001", "CUP-001");
    }

    @Test
    void keyword는_sku와_이름_부분일치_대소문자무시() throws Exception {
        assertThat(skus(search("?keyword=bean"))).containsExactly("BEAN-001", "BEAN-002");
        assertThat(skus(search("?keyword=우유"))).containsExactly("MILK-001");
    }

    @Test
    void category_정확일치() throws Exception {
        assertThat(skus(search("?category=원두"))).containsExactly("BEAN-001", "BEAN-002");
        assertThat(skus(search("?category=원"))).isEmpty();
    }

    @Test
    void active_필터() throws Exception {
        assertThat(skus(search("?active=false"))).containsExactly("CUP-001");
        assertThat(skus(search("?active=true"))).hasSize(3);
    }

    @Test
    void 조건_조합() throws Exception {
        assertThat(skus(search("?keyword=콜롬비아&category=원두&active=true"))).containsExactly("BEAN-002");
    }

    @Test
    void 페이징_totalElements와_totalPages() throws Exception {
        JsonNode page = search("?page=1&size=3");
        assertThat(skus(page)).containsExactly("CUP-001");
        assertThat(page.get("page").asInt()).isEqualTo(1);
        assertThat(page.get("size").asInt()).isEqualTo(3);
        assertThat(page.get("totalElements").asLong()).isEqualTo(4);
        assertThat(page.get("totalPages").asInt()).isEqualTo(2);
    }

    @Test
    void 다른_매장_품목은_검색_안됨() throws Exception {
        Owner other = signup(mvc);
        createItem(mvc, other.token(), "BEAN-999", "남의 원두");
        assertThat(skus(search("?keyword=bean"))).containsExactly("BEAN-001", "BEAN-002");
    }
}
