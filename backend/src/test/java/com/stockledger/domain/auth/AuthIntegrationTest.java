package com.stockledger.domain.auth;

import static com.stockledger.support.TestFixtures.PASSWORD;
import static com.stockledger.support.TestFixtures.login;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.domain.member.Role;
import com.stockledger.global.security.JwtProvider;
import com.stockledger.global.security.LoginMember;
import com.stockledger.support.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class AuthIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JwtProvider jwtProvider;

    private JsonNode signup(String email) throws Exception {
        return postJson(mvc, null, "/api/auth/signup",
                Map.of("storeName", "카페 원두", "ownerName", "김사장", "email", email, "password", PASSWORD), 201);
    }

    @Test
    void signup_매장과_OWNER_생성_후_로그인하면_토큰_발급() throws Exception {
        String email = uniqueEmail();
        JsonNode created = signup(email);

        JsonNode loginRes = postJson(mvc, null, "/api/auth/login", Map.of("email", email, "password", PASSWORD), 200);
        assertThat(loginRes.get("expiresIn").asLong()).isEqualTo(604800);

        LoginMember me = jwtProvider.parse(loginRes.get("accessToken").asText());
        assertThat(me.role()).isEqualTo(Role.OWNER);
        assertThat(me.storeId()).isEqualTo(created.get("storeId").asLong());
        assertThat(me.memberId()).isEqualTo(created.get("memberId").asLong());
    }

    @Test
    void signup_이메일_중복은_대소문자_공백_무시하고_409() throws Exception {
        String local = uniqueEmail();
        signup("  " + local.toUpperCase() + " ");

        JsonNode res = postJson(mvc, null, "/api/auth/signup",
                Map.of("storeName", "다른매장", "ownerName", "이사장", "email", local, "password", PASSWORD), 409);
        assertThat(res.get("code").asText()).isEqualTo("DUPLICATE_EMAIL");
    }

    @Test
    void login_이메일_대소문자_공백_무시() throws Exception {
        String email = uniqueEmail();
        signup(email);
        assertThat(login(mvc, " " + email.toUpperCase(), PASSWORD)).isNotBlank();
    }

    @Test
    void login_비밀번호_틀리면_401_INVALID_CREDENTIALS() throws Exception {
        String email = uniqueEmail();
        signup(email);
        JsonNode res = postJson(mvc, null, "/api/auth/login", Map.of("email", email, "password", "wrong-password"), 401);
        assertThat(res.get("code").asText()).isEqualTo("INVALID_CREDENTIALS");
    }

    @Test
    void login_없는_이메일도_401_INVALID_CREDENTIALS() throws Exception {
        JsonNode res = postJson(mvc, null, "/api/auth/login", Map.of("email", uniqueEmail(), "password", PASSWORD), 401);
        assertThat(res.get("code").asText()).isEqualTo("INVALID_CREDENTIALS");
    }

    @Test
    void signup_검증_실패는_400_INVALID_INPUT() throws Exception {
        JsonNode res = postJson(mvc, null, "/api/auth/signup",
                Map.of("storeName", "", "ownerName", "김사장", "email", "not-an-email", "password", "short"), 400);
        assertThat(res.get("code").asText()).isEqualTo("INVALID_INPUT");
        assertThat(res.get("message").asText()).contains("storeName", "email", "password");
    }

    @Test
    void 토큰_없이_보호된_API_호출하면_401_JSON() throws Exception {
        mvc.perform(get("/api/warehouses"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void 위조된_토큰은_401() throws Exception {
        mvc.perform(get("/api/warehouses").header("Authorization", "Bearer abc.def.ghi"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }
}
