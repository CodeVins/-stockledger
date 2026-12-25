package com.stockledger.domain.stock;

import static com.stockledger.support.TestFixtures.JSON;
import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.openStock;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.sql.Connection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 관리 표시를 바꾸는 트랜잭션이 커밋되기 전에 들어온 재고 변경은 그 커밋을 기다렸다가 새 표시로 처리돼야 한다
 * (기다리지 않으면 관리 품목인데 로트 없는 잔액이 생긴다). 표시 변경은 품목 행 UPDATE를 커밋하지 않은 연결로 흉내 낸다.
 */
@IntegrationTest
class LotTrackingRaceIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired DataSource dataSource;

    Owner owner;
    long wh;
    long other;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        wh = createWarehouse(mvc, owner.token(), "본점");
        other = createWarehouse(mvc, owner.token(), "지점");
    }

    private CompletableFuture<MvcResult> postAsync(String url, Map<String, Object> body) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return mvc.perform(post(url).header("Authorization", "Bearer " + owner.token())
                        .header("Idempotency-Key", newKey()).contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(body))).andReturn();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    /** 표시를 켜는 중(미커밋)에 시작한 업무: 커밋 전에는 끝나지 않고, 커밋 뒤 새 표시로 처리된다. */
    private JsonNode racing(long itemId, String url, Map<String, Object> body) throws Exception {
        try (Connection c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            c.createStatement().executeUpdate("UPDATE item SET lot_tracked = true WHERE id = " + itemId);
            CompletableFuture<MvcResult> f = postAsync(url, body);
            Thread.sleep(1500);
            assertThat(f).as("표시 변경 커밋 전에 끝나면 옛 표시로 처리된 것").isNotDone();
            c.commit();
            return JSON.readTree(f.get(10, TimeUnit.SECONDS).getResponse().getContentAsString());
        }
    }

    @Test
    void 표시_켜는_중_반품은_커밋을_기다려_유통기한을_요구() throws Exception {
        long x = createItem(mvc, owner.token(), "MILK", "우유");
        JsonNode res = racing(x, "/api/returns",
                Map.of("itemId", x, "warehouseId", wh, "qty", 1, "memo", "반품"));
        assertThat(res.get("code").asText()).isEqualTo("EXPIRY_REQUIRED");
    }

    @Test
    void 표시_켜는_중_이동_요청은_커밋을_기다려_로트로_검사() throws Exception {
        long x = createItem(mvc, owner.token(), "MILK", "우유");
        openStock(mvc, owner.token(), x, wh, "3");
        JsonNode res = racing(x, "/api/transfers", Map.of("fromWarehouseId", wh, "toWarehouseId", other,
                "lines", List.of(Map.of("itemId", x, "qty", 1))));
        assertThat(res.get("code").asText()).isEqualTo("INSUFFICIENT_STOCK");
    }
}
