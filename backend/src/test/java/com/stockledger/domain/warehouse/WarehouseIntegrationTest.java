package com.stockledger.domain.warehouse;

import static com.stockledger.support.TestFixtures.createMember;
import static com.stockledger.support.TestFixtures.createWarehouse;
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
class WarehouseIntegrationTest {

    @Autowired MockMvc mvc;

    @Test
    void manager가_등록_수정_가능() throws Exception {
        Owner owner = signup(mvc);
        String manager = createMember(mvc, owner.token(), "MANAGER");

        JsonNode created = postJson(mvc, manager, "/api/warehouses", Map.of("name", "1호점", "type", "STORE"), 201);
        assertThat(created.get("type").asText()).isEqualTo("STORE");
        assertThat(created.get("active").asBoolean()).isTrue();

        JsonNode updated = patchJson(mvc, manager, "/api/warehouses/" + created.get("id").asLong(),
                Map.of("name", "본점"), 200);
        assertThat(updated.get("name").asText()).isEqualTo("본점");
        assertThat(updated.get("type").asText()).isEqualTo("STORE");
    }

    @Test
    void staff는_조회만_가능_쓰기는_403() throws Exception {
        Owner owner = signup(mvc);
        Long id = createWarehouse(mvc, owner.token(), "중앙창고");
        String staff = createMember(mvc, owner.token(), "STAFF");

        assertThat(getJson(mvc, staff, "/api/warehouses", 200)).hasSize(1);
        postJson(mvc, staff, "/api/warehouses", Map.of("name", "새창고", "type", "WAREHOUSE"), 403);
        patchJson(mvc, staff, "/api/warehouses/" + id, Map.of("name", "x"), 403);
    }

    @Test
    void 같은_매장_이름_중복은_409_다른_매장은_허용() throws Exception {
        Owner a = signup(mvc);
        Owner b = signup(mvc);
        createWarehouse(mvc, a.token(), "중앙창고");

        JsonNode dup = postJson(mvc, a.token(), "/api/warehouses", Map.of("name", "중앙창고", "type", "STORE"), 409);
        assertThat(dup.get("code").asText()).isEqualTo("DUPLICATE_WAREHOUSE_NAME");
        createWarehouse(mvc, b.token(), "중앙창고");
    }

    @Test
    void 수정으로_다른_창고와_같은_이름이_되면_409_자기_이름_유지는_허용() throws Exception {
        Owner a = signup(mvc);
        createWarehouse(mvc, a.token(), "중앙창고");
        Long second = createWarehouse(mvc, a.token(), "2창고");

        patchJson(mvc, a.token(), "/api/warehouses/" + second, Map.of("name", "중앙창고"), 409);
        patchJson(mvc, a.token(), "/api/warehouses/" + second, Map.of("name", "2창고", "type", "STORE"), 200);
    }

    @Test
    void 다른_매장_창고_수정하면_404_목록에도_안_섞임() throws Exception {
        Owner a = signup(mvc);
        Owner b = signup(mvc);
        Long idOfA = createWarehouse(mvc, a.token(), "A창고");

        JsonNode res = patchJson(mvc, b.token(), "/api/warehouses/" + idOfA, Map.of("name", "탈취"), 404);
        assertThat(res.get("code").asText()).isEqualTo("WAREHOUSE_NOT_FOUND");
        assertThat(getJson(mvc, b.token(), "/api/warehouses", 200)).isEmpty();
    }

    @Test
    void 비활성화하면_active_true_필터에서_제외() throws Exception {
        Owner a = signup(mvc);
        Long id = createWarehouse(mvc, a.token(), "닫은창고");
        createWarehouse(mvc, a.token(), "운영창고");
        patchJson(mvc, a.token(), "/api/warehouses/" + id, Map.of("active", false), 200);

        JsonNode active = getJson(mvc, a.token(), "/api/warehouses?active=true", 200);
        assertThat(active).hasSize(1);
        assertThat(active.get(0).get("name").asText()).isEqualTo("운영창고");
        assertThat(getJson(mvc, a.token(), "/api/warehouses", 200)).hasSize(2);
    }

    @Test
    void 잘못된_type은_400() throws Exception {
        Owner a = signup(mvc);
        JsonNode res = postJson(mvc, a.token(), "/api/warehouses", Map.of("name", "x", "type", "SHOP"), 400);
        assertThat(res.get("code").asText()).isEqualTo("INVALID_INPUT");
    }

    @Test
    void 주소_등록_유지_지우기() throws Exception {
        Owner owner = signup(mvc);
        JsonNode created = postJson(mvc, owner.token(), "/api/warehouses",
                Map.of("name", "1호점", "type", "STORE", "address", "서울시 1"), 201);
        assertThat(created.get("address").asText()).isEqualTo("서울시 1");
        String url = "/api/warehouses/" + created.get("id").asLong();

        assertThat(patchJson(mvc, owner.token(), url, Map.of("name", "본점"), 200).get("address").asText())
                .isEqualTo("서울시 1");
        assertThat(patchJson(mvc, owner.token(), url, Map.of("address", ""), 200).get("address").isNull()).isTrue();
    }
}
