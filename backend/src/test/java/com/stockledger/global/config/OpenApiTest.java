package com.stockledger.global.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockledger.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class OpenApiTest {

    @Autowired MockMvc mvc;

    @Test
    void api_docs에_주요_경로와_Bearer_인증이_있다() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("재고노트 API"))
                .andExpect(jsonPath("$.paths['/api/items']").exists())
                .andExpect(jsonPath("$.paths['/api/auth/signup']").exists())
                .andExpect(jsonPath("$.paths['/api/items/{itemId}/policies/{warehouseId}']").exists())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"));
    }
}
