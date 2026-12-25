package com.stockledger.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** 통합 테스트용 데이터 생성 도우미. 테스트마다 고유 이메일·매장을 만들어 서로 간섭하지 않게 한다. */
public final class TestFixtures {

    public static final ObjectMapper JSON = new ObjectMapper();
    public static final String PASSWORD = "password1234";

    private TestFixtures() {
    }

    public record Owner(String token, Long storeId, Long memberId, String email) {
    }

    public static String uniqueEmail() {
        return "u" + UUID.randomUUID().toString().substring(0, 12) + "@test.com";
    }

    public static Owner signup(MockMvc mvc) throws Exception {
        String email = uniqueEmail();
        JsonNode res = postJson(mvc, null, "/api/auth/signup",
                Map.of("storeName", "테스트매장", "ownerName", "사장", "email", email, "password", PASSWORD), 201);
        String token = login(mvc, email, PASSWORD);
        return new Owner(token, res.get("storeId").asLong(), res.get("memberId").asLong(), email);
    }

    public static String login(MockMvc mvc, String email, String password) throws Exception {
        return postJson(mvc, null, "/api/auth/login", Map.of("email", email, "password", password), 200)
                .get("accessToken").asText();
    }

    /** OWNER 토큰으로 직원을 등록하고 그 직원으로 로그인한 토큰을 돌려준다. */
    public static String createMember(MockMvc mvc, String ownerToken, String role) throws Exception {
        String email = uniqueEmail();
        postJson(mvc, ownerToken, "/api/members",
                Map.of("name", "직원", "email", email, "password", PASSWORD, "role", role), 201);
        return login(mvc, email, PASSWORD);
    }

    public static String bearer(String token) {
        return "Bearer " + token;
    }

    public static String json(Object body) throws Exception {
        return JSON.writeValueAsString(body);
    }

    /** POST 후 기대 상태를 검증하고 응답 JSON을 돌려준다. token이 null이면 인증 헤더 없이 보낸다. */
    public static JsonNode postJson(MockMvc mvc, String token, String url, Object body, int expectedStatus)
            throws Exception {
        var req = post(url).contentType(MediaType.APPLICATION_JSON).content(json(body));
        if (token != null) {
            req.header(HttpHeaders.AUTHORIZATION, bearer(token));
        }
        MvcResult result = mvc.perform(req).andExpect(status().is(expectedStatus)).andReturn();
        return readJson(result);
    }

    public static JsonNode getJson(MockMvc mvc, String token, String url, int expectedStatus) throws Exception {
        MvcResult result = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url)
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().is(expectedStatus)).andReturn();
        return readJson(result);
    }

    public static JsonNode patchJson(MockMvc mvc, String token, String url, Object body, int expectedStatus)
            throws Exception {
        MvcResult result = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(url)
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content(json(body)))
                .andExpect(status().is(expectedStatus)).andReturn();
        return readJson(result);
    }

    public static JsonNode putJson(MockMvc mvc, String token, String url, Object body, int expectedStatus)
            throws Exception {
        MvcResult result = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(url)
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content(json(body)))
                .andExpect(status().is(expectedStatus)).andReturn();
        return readJson(result);
    }

    public static Long createWarehouse(MockMvc mvc, String token, String name) throws Exception {
        return postJson(mvc, token, "/api/warehouses", Map.of("name", name, "type", "WAREHOUSE"), 201)
                .get("id").asLong();
    }

    public static Long createSupplier(MockMvc mvc, String token, String name) throws Exception {
        return postJson(mvc, token, "/api/suppliers", Map.of("name", name, "leadTimeDays", 2), 201)
                .get("id").asLong();
    }

    public static Long createItem(MockMvc mvc, String token, String sku, String name) throws Exception {
        return postJson(mvc, token, "/api/items", Map.of("sku", sku, "name", name, "unit", "kg"), 201)
                .get("id").asLong();
    }

    /** 묶음이 있는 품목(단위 개). 예: 박스/24. */
    public static Long createPackItem(MockMvc mvc, String token, String sku, String name, String packName,
                                      String packSize) throws Exception {
        return postJson(mvc, token, "/api/items", Map.of("sku", sku, "name", name, "unit", "개",
                "packName", packName, "packSize", packSize), 201).get("id").asLong();
    }

    /** Idempotency-Key 헤더를 붙인 POST. key가 null이면 헤더 없이 보낸다. */
    public static JsonNode postWithKey(MockMvc mvc, String token, String url, Object body, String key,
                                       int expectedStatus) throws Exception {
        var req = post(url).contentType(MediaType.APPLICATION_JSON).content(json(body))
                .header(HttpHeaders.AUTHORIZATION, bearer(token));
        if (key != null) {
            req.header("Idempotency-Key", key);
        }
        return readJson(mvc.perform(req).andExpect(status().is(expectedStatus)).andReturn());
    }

    public static String newKey() {
        return UUID.randomUUID().toString();
    }

    public static JsonNode openStock(MockMvc mvc, String token, Long itemId, Long warehouseId, String qty)
            throws Exception {
        return postWithKey(mvc, token, "/api/stocks/opening",
                Map.of("itemId", itemId, "warehouseId", warehouseId, "qty", new java.math.BigDecimal(qty)),
                newKey(), 201);
    }

    public static JsonNode readJson(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return body.isBlank() ? JSON.nullNode() : JSON.readTree(body);
    }
}
