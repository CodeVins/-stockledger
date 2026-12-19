package com.stockledger.domain.stock;

import static com.stockledger.domain.stock.LotTestSupport.TODAY;
import static com.stockledger.domain.stock.LotTestSupport.createLotItem;
import static com.stockledger.domain.stock.LotTestSupport.returnIn;
import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.openStock;
import static com.stockledger.support.TestFixtures.patchJson;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.postWithKey;
import static com.stockledger.support.TestFixtures.putJson;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** 1단계에서 관리 품목의 이동·실사는 막는다(2단계에서 로트 처리). */
@IntegrationTest
class LotUnsupportedIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    Owner owner;
    long main;
    long branch;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        main = createWarehouse(mvc, owner.token(), "본점");
        branch = createWarehouse(mvc, owner.token(), "지점");
    }

    private JsonNode transfer(long itemId, int status) throws Exception {
        return postWithKey(mvc, owner.token(), "/api/transfers", Map.of("fromWarehouseId", main,
                "toWarehouseId", branch, "lines", List.of(Map.of("itemId", itemId, "qty", 1))), newKey(), status);
    }

    @Test
    void 관리_품목_이동_요청_409() throws Exception {
        long x = createLotItem(mvc, owner.token(), "MILK", "우유");
        returnIn(mvc, owner.token(), x, main, 3, TODAY.plusDays(5));
        assertThat(transfer(x, 409).get("code").asText()).isEqualTo("LOT_NOT_SUPPORTED");
    }

    @Test
    void 비관리_품목_이동은_그대로() throws Exception {
        long y = createItem(mvc, owner.token(), "CUP", "컵");
        openStock(mvc, owner.token(), y, main, "3");
        transfer(y, 201);
    }

    @Test
    void 관리_품목_실사_줄_입력_409() throws Exception {
        long x = createLotItem(mvc, owner.token(), "MILK", "우유");
        long id = postJson(mvc, owner.token(), "/api/stock-counts", Map.of("warehouseId", main), 201)
                .get("id").asLong();
        JsonNode res = putJson(mvc, owner.token(), "/api/stock-counts/" + id + "/lines/" + x,
                Map.of("countedQty", new BigDecimal("2")), 409);
        assertThat(res.get("code").asText()).isEqualTo("LOT_NOT_SUPPORTED");
    }

    @Test
    void 표시_켜기_전_실사_줄은_확정_409() throws Exception {
        long y = createItem(mvc, owner.token(), "CUP", "컵");
        long id = postJson(mvc, owner.token(), "/api/stock-counts", Map.of("warehouseId", main), 201)
                .get("id").asLong();
        putJson(mvc, owner.token(), "/api/stock-counts/" + id + "/lines/" + y,
                Map.of("countedQty", new BigDecimal("3")), 200);
        patchJson(mvc, owner.token(), "/api/items/" + y, Map.of("lotTracked", true), 200);

        JsonNode res = postWithKey(mvc, owner.token(), "/api/stock-counts/" + id + "/complete", Map.of(), newKey(), 409);

        assertThat(res.get("code").asText()).isEqualTo("LOT_NOT_SUPPORTED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM stock_ledger WHERE item_id = ?", Integer.class, y))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT status FROM stock_count WHERE id = ?", String.class, id))
                .isEqualTo("OPEN");
        assertThat(jdbc.queryForList("SELECT on_hand FROM stock_balance WHERE item_id = ?", BigDecimal.class, y))
                .allSatisfy(v -> assertThat(v).isEqualByComparingTo("0"));
    }
}
