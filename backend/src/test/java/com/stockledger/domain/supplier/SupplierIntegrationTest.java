package com.stockledger.domain.supplier;

import static com.stockledger.support.TestFixtures.createMember;
import static com.stockledger.support.TestFixtures.createSupplier;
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
class SupplierIntegrationTest {

    @Autowired MockMvc mvc;

    @Test
    void manager가_등록_수정_가능() throws Exception {
        Owner owner = signup(mvc);
        String manager = createMember(mvc, owner.token(), "MANAGER");

        JsonNode created = postJson(mvc, manager, "/api/suppliers",
                Map.of("name", "원두상사", "leadTimeDays", 3, "contact", "010-1234-5678"), 201);
        assertThat(created.get("leadTimeDays").asInt()).isEqualTo(3);

        JsonNode updated = patchJson(mvc, manager, "/api/suppliers/" + created.get("id").asLong(),
                Map.of("leadTimeDays", 5), 200);
        assertThat(updated.get("leadTimeDays").asInt()).isEqualTo(5);
        assertThat(updated.get("contact").asText()).isEqualTo("010-1234-5678");
    }

    @Test
    void staff는_조회만_가능_쓰기는_403() throws Exception {
        Owner owner = signup(mvc);
        Long id = createSupplier(mvc, owner.token(), "우유상회");
        String staff = createMember(mvc, owner.token(), "STAFF");

        assertThat(getJson(mvc, staff, "/api/suppliers", 200)).hasSize(1);
        postJson(mvc, staff, "/api/suppliers", Map.of("name", "x", "leadTimeDays", 1), 403);
        patchJson(mvc, staff, "/api/suppliers/" + id, Map.of("leadTimeDays", 9), 403);
    }

    @Test
    void 같은_매장_이름_중복은_409_다른_매장은_허용() throws Exception {
        Owner a = signup(mvc);
        Owner b = signup(mvc);
        createSupplier(mvc, a.token(), "원두상사");

        JsonNode dup = postJson(mvc, a.token(), "/api/suppliers", Map.of("name", "원두상사", "leadTimeDays", 1), 409);
        assertThat(dup.get("code").asText()).isEqualTo("DUPLICATE_SUPPLIER_NAME");
        createSupplier(mvc, b.token(), "원두상사");
    }

    @Test
    void 다른_매장_공급처_수정하면_404_목록에도_안_섞임() throws Exception {
        Owner a = signup(mvc);
        Owner b = signup(mvc);
        Long idOfA = createSupplier(mvc, a.token(), "A공급처");

        JsonNode res = patchJson(mvc, b.token(), "/api/suppliers/" + idOfA, Map.of("leadTimeDays", 9), 404);
        assertThat(res.get("code").asText()).isEqualTo("SUPPLIER_NOT_FOUND");
        assertThat(getJson(mvc, b.token(), "/api/suppliers", 200)).isEmpty();
    }

    @Test
    void 비활성화하면_active_true_필터에서_제외() throws Exception {
        Owner a = signup(mvc);
        Long id = createSupplier(mvc, a.token(), "거래중단");
        createSupplier(mvc, a.token(), "거래중");
        patchJson(mvc, a.token(), "/api/suppliers/" + id, Map.of("active", false), 200);

        assertThat(getJson(mvc, a.token(), "/api/suppliers?active=true", 200)).hasSize(1);
        assertThat(getJson(mvc, a.token(), "/api/suppliers?active=false", 200)).hasSize(1);
    }

    @Test
    void leadTimeDays_음수는_400() throws Exception {
        Owner a = signup(mvc);
        JsonNode res = postJson(mvc, a.token(), "/api/suppliers", Map.of("name", "x", "leadTimeDays", -1), 400);
        assertThat(res.get("code").asText()).isEqualTo("INVALID_INPUT");
        Long id = createSupplier(mvc, a.token(), "y");
        patchJson(mvc, a.token(), "/api/suppliers/" + id, Map.of("leadTimeDays", -1), 400);
    }
}
