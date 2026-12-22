package com.stockledger.domain.store;

import static com.stockledger.support.TestFixtures.createMember;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.patchJson;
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
class StoreIntegrationTest {

    @Autowired MockMvc mvc;

    private static final Map<String, String> PROFILE = Map.of(
            "representative", "홍길동", "businessNo", "123-45-67890",
            "address", "서울시 마포구 1", "phone", "02-000-0000");

    @Test
    void 사장이_매장_정보를_저장하고_전원이_조회() throws Exception {
        Owner owner = signup(mvc);
        String before = getJson(mvc, owner.token(), "/api/store", 200).get("name").asText();
        patchJson(mvc, owner.token(), "/api/store", PROFILE, 200);

        String staff = createMember(mvc, owner.token(), "STAFF");
        JsonNode got = getJson(mvc, staff, "/api/store", 200);
        assertThat(got.get("name").asText()).isEqualTo(before).isNotBlank();
        assertThat(got.get("representative").asText()).isEqualTo("홍길동");
        assertThat(got.get("businessNo").asText()).isEqualTo("123-45-67890");
        assertThat(got.get("address").asText()).isEqualTo("서울시 마포구 1");
        assertThat(got.get("phone").asText()).isEqualTo("02-000-0000");
    }

    @Test
    void null은_유지_빈문자는_지움() throws Exception {
        Owner owner = signup(mvc);
        patchJson(mvc, owner.token(), "/api/store", PROFILE, 200);

        JsonNode got = patchJson(mvc, owner.token(), "/api/store", Map.of("phone", ""), 200);
        assertThat(got.get("phone").isNull()).isTrue();
        assertThat(got.get("representative").asText()).isEqualTo("홍길동");
    }

    @Test
    void 매니저_수정은_403() throws Exception {
        Owner owner = signup(mvc);
        String manager = createMember(mvc, owner.token(), "MANAGER");
        patchJson(mvc, manager, "/api/store", PROFILE, 403);
    }

    @Test
    void 다른_매장과_격리() throws Exception {
        Owner a = signup(mvc);
        Owner b = signup(mvc);
        patchJson(mvc, a.token(), "/api/store", PROFILE, 200);
        assertThat(getJson(mvc, b.token(), "/api/store", 200).get("representative").isNull()).isTrue();
    }

    @Test
    void 이름_공백만은_400() throws Exception {
        Owner owner = signup(mvc);
        patchJson(mvc, owner.token(), "/api/store", Map.of("name", "  "), 400);
    }
}
