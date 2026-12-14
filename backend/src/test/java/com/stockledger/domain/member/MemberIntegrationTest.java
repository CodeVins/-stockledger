package com.stockledger.domain.member;

import static com.stockledger.support.TestFixtures.PASSWORD;
import static com.stockledger.support.TestFixtures.bearer;
import static com.stockledger.support.TestFixtures.createMember;
import static com.stockledger.support.TestFixtures.json;
import static com.stockledger.support.TestFixtures.login;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.readJson;
import static com.stockledger.support.TestFixtures.signup;
import static com.stockledger.support.TestFixtures.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class MemberIntegrationTest {

    @Autowired MockMvc mvc;

    private long register(String ownerToken, String email, String role) throws Exception {
        return postJson(mvc, ownerToken, "/api/members",
                Map.of("name", "알바", "email", email, "password", PASSWORD, "role", role), 201)
                .get("id").asLong();
    }

    private ResultActions patchMember(String token, long id, Map<String, Object> body) throws Exception {
        return mvc.perform(patch("/api/members/" + id).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(json(body)));
    }

    private JsonNode getJson(String token, String url) throws Exception {
        return readJson(mvc.perform(get(url).header("Authorization", bearer(token)))
                .andExpect(status().isOk()).andReturn());
    }

    @Test
    void me는_내_정보와_매장명을_준다() throws Exception {
        Owner owner = signup(mvc);
        JsonNode me = getJson(owner.token(), "/api/members/me");
        assertThat(me.get("id").asLong()).isEqualTo(owner.memberId());
        assertThat(me.get("role").asText()).isEqualTo("OWNER");
        assertThat(me.get("storeId").asLong()).isEqualTo(owner.storeId());
        assertThat(me.get("storeName").asText()).isEqualTo("테스트매장");
    }

    @Test
    void owner가_staff_등록하면_목록에_보이고_staff_로그인_가능() throws Exception {
        Owner owner = signup(mvc);
        String email = uniqueEmail();
        register(owner.token(), email, "STAFF");

        JsonNode list = getJson(owner.token(), "/api/members");
        assertThat(list).hasSize(2);
        assertThat(list.findValuesAsText("email")).contains(email);
        assertThat(login(mvc, email, PASSWORD)).isNotBlank();
    }

    @Test
    void 직원_등록시_role_OWNER면_400_INVALID_ROLE() throws Exception {
        Owner owner = signup(mvc);
        JsonNode res = postJson(mvc, owner.token(), "/api/members",
                Map.of("name", "x", "email", uniqueEmail(), "password", PASSWORD, "role", "OWNER"), 400);
        assertThat(res.get("code").asText()).isEqualTo("INVALID_ROLE");
    }

    @Test
    void 직원_이메일_중복은_409() throws Exception {
        Owner owner = signup(mvc);
        JsonNode res = postJson(mvc, owner.token(), "/api/members",
                Map.of("name", "x", "email", owner.email().toUpperCase(), "password", PASSWORD, "role", "STAFF"), 409);
        assertThat(res.get("code").asText()).isEqualTo("DUPLICATE_EMAIL");
    }

    @Test
    void manager가_직원_등록하면_403() throws Exception {
        Owner owner = signup(mvc);
        String manager = createMember(mvc, owner.token(), "MANAGER");
        JsonNode res = postJson(mvc, manager, "/api/members",
                Map.of("name", "x", "email", uniqueEmail(), "password", PASSWORD, "role", "STAFF"), 403);
        assertThat(res.get("code").asText()).isEqualTo("FORBIDDEN");
    }

    @Test
    void staff가_직원_목록_조회하면_403() throws Exception {
        Owner owner = signup(mvc);
        String staff = createMember(mvc, owner.token(), "STAFF");
        mvc.perform(get("/api/members").header("Authorization", bearer(staff)))
                .andExpect(status().isForbidden());
    }

    @Test
    void 다른_매장_직원_수정하면_404() throws Exception {
        Owner a = signup(mvc);
        Owner b = signup(mvc);
        long staffOfA = register(a.token(), uniqueEmail(), "STAFF");

        patchMember(b.token(), staffOfA, Map.of("role", "MANAGER"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));
    }

    @Test
    void 목록에_다른_매장_직원이_안_섞임() throws Exception {
        Owner a = signup(mvc);
        Owner b = signup(mvc);
        register(a.token(), uniqueEmail(), "STAFF");

        JsonNode list = getJson(b.token(), "/api/members");
        assertThat(list).hasSize(1);
        assertThat(list.get(0).get("id").asLong()).isEqualTo(b.memberId());
    }

    @Test
    void owner가_역할_변경과_비활성화() throws Exception {
        Owner owner = signup(mvc);
        long id = register(owner.token(), uniqueEmail(), "STAFF");
        patchMember(owner.token(), id, Map.of("role", "MANAGER", "active", false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void 비활성화된_직원은_로그인_401_INVALID_CREDENTIALS() throws Exception {
        Owner owner = signup(mvc);
        String email = uniqueEmail();
        long id = register(owner.token(), email, "STAFF");
        patchMember(owner.token(), id, Map.of("active", false)).andExpect(status().isOk());

        JsonNode res = postJson(mvc, null, "/api/auth/login", Map.of("email", email, "password", PASSWORD), 401);
        assertThat(res.get("code").asText()).isEqualTo("INVALID_CREDENTIALS");
    }

    @Test
    void 비활성화된_직원의_기존_토큰은_401() throws Exception {
        Owner owner = signup(mvc);
        String email = uniqueEmail();
        long id = register(owner.token(), email, "STAFF");
        String staffToken = login(mvc, email, PASSWORD);
        patchMember(owner.token(), id, Map.of("active", false)).andExpect(status().isOk());

        mvc.perform(get("/api/members/me").header("Authorization", bearer(staffToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void 강등된_직원의_기존_토큰은_새_역할로_검사() throws Exception {
        Owner owner = signup(mvc);
        String email = uniqueEmail();
        long id = register(owner.token(), email, "MANAGER");
        String managerToken = login(mvc, email, PASSWORD);
        patchMember(owner.token(), id, Map.of("role", "STAFF")).andExpect(status().isOk());

        postJson(mvc, managerToken, "/api/warehouses", Map.of("name", "창고X", "type", "WAREHOUSE"), 403);
    }

    @Test
    void owner가_자기_자신_비활성화하면_400_CANNOT_MODIFY_OWNER() throws Exception {
        Owner owner = signup(mvc);
        patchMember(owner.token(), owner.memberId(), Map.of("active", false))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CANNOT_MODIFY_OWNER"));
    }

    @Test
    void 비밀번호_변경_후_새_비밀번호로_로그인() throws Exception {
        Owner owner = signup(mvc);
        mvc.perform(patch("/api/members/me/password").header("Authorization", bearer(owner.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("currentPassword", PASSWORD, "newPassword", "newPassword99"))))
                .andExpect(status().isNoContent());
        assertThat(login(mvc, owner.email(), "newPassword99")).isNotBlank();
    }

    @Test
    void 현재_비밀번호_틀리면_400_WRONG_PASSWORD() throws Exception {
        Owner owner = signup(mvc);
        mvc.perform(patch("/api/members/me/password").header("Authorization", bearer(owner.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("currentPassword", "wrong-pass", "newPassword", "newPassword99"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WRONG_PASSWORD"));
    }
}
