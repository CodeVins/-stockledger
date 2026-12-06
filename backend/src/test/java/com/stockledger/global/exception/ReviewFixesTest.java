package com.stockledger.global.exception;

import static com.stockledger.support.TestFixtures.bearer;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.signup;
import static com.stockledger.support.TestFixtures.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.io.InputStream;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** 최종 리뷰에서 나온 Important 항목 회귀 테스트. */
@IntegrationTest
class ReviewFixesTest {

    @Autowired MockMvc mvc;

    @Test
    void 지원하지_않는_메서드는_405_JSON() throws Exception {
        Owner owner = signup(mvc);
        mvc.perform(delete("/api/warehouses/1").header("Authorization", bearer(owner.token())))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void 지원하지_않는_Content_Type은_415_JSON() throws Exception {
        Owner owner = signup(mvc);
        mvc.perform(post("/api/items").header("Authorization", bearer(owner.token()))
                        .contentType(MediaType.TEXT_PLAIN).content("sku=A"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    void 비밀번호가_72바이트를_넘으면_400() throws Exception {
        String korean25 = "가".repeat(25); // 25자, UTF-8 75바이트
        JsonNode res = postJson(mvc, null, "/api/auth/signup",
                Map.of("storeName", "매장", "ownerName", "사장", "email", uniqueEmail(), "password", korean25), 400);
        assertThat(res.get("code").asText()).isEqualTo("INVALID_INPUT");
        assertThat(res.get("message").asText()).contains("password");
    }

    @Test
    void 한글_비밀번호_72바이트_이하는_허용() throws Exception {
        postJson(mvc, null, "/api/auth/signup",
                Map.of("storeName", "매장", "ownerName", "사장", "email", uniqueEmail(), "password", "가".repeat(24)), 201);
    }

    @Test
    void 기본_설정에는_JWT_비밀키_기본값이_없다() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/application.yml")) {
            String yml = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            assertThat(yml).contains("secret: ${JWT_SECRET}");
        }
    }
}
