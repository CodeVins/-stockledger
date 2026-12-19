package com.stockledger.domain.report;

import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.openStock;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.postWithKey;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.domain.report.dto.LedgerMismatch;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class LedgerReconcileServiceTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired LedgerReconcileService reconcileService;

    Owner owner;
    long main;
    long branch;
    long bean;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        main = createWarehouse(mvc, owner.token(), "본점");
        branch = createWarehouse(mvc, owner.token(), "1호점");
        bean = createItem(mvc, owner.token(), "BEAN", "원두");
        openStock(mvc, owner.token(), bean, main, "10");
        postWithKey(mvc, owner.token(), "/api/issues",
                Map.of("itemId", bean, "warehouseId", main, "qty", "2", "purpose", "SALE"), newKey(), 201);
        JsonNode t = postWithKey(mvc, owner.token(), "/api/transfers", Map.of("fromWarehouseId", main,
                "toWarehouseId", branch, "lines", List.of(Map.of("itemId", bean, "qty", "3"))), newKey(), 201);
        long id = t.get("id").asLong();
        postWithKey(mvc, owner.token(), "/api/transfers/" + id + "/ship", Map.of(), newKey(), 200);
        postWithKey(mvc, owner.token(), "/api/transfers/" + id + "/receive", Map.of("lines",
                List.of(Map.of("lineId", t.get("lines").get(0).get("lineId").asLong(), "receivedQty", "2.5"))),
                newKey(), 200);
    }

    @Test
    void 정상_업무_후_불일치_없음() {
        assertThat(reconcileService.mismatches(owner.storeId())).isEmpty();
    }

    @Test
    void 잔액을_직접_바꾸면_잡힌다() {
        jdbc.update("UPDATE stock_balance SET on_hand = on_hand + 1 WHERE item_id = ? AND warehouse_id = ?",
                bean, branch);
        List<LedgerMismatch> found = reconcileService.mismatches(owner.storeId());
        assertThat(found).hasSize(1);
        LedgerMismatch m = found.get(0);
        assertThat(m.itemId()).isEqualTo(bean);
        assertThat(m.warehouseId()).isEqualTo(branch);
        assertThat(m.ledgerSum()).isEqualByComparingTo("2.5");
        assertThat(m.onHand()).isEqualByComparingTo("3.5");
        assertThat(m.kind()).isEqualTo("BALANCE");
    }

    @Test
    void 로트를_직접_바꾸면_두_가지로_잡힌다() throws Exception {
        long milk = postJson(mvc, owner.token(), "/api/items",
                Map.of("sku", "MILK", "name", "우유", "unit", "팩", "lotTracked", true), 201).get("id").asLong();
        postWithKey(mvc, owner.token(), "/api/returns", Map.of("itemId", milk, "warehouseId", main, "qty", 3,
                "memo", "반품", "expiresOn", "2099-01-01"), newKey(), 201);
        assertThat(reconcileService.mismatches(owner.storeId())).isEmpty();

        jdbc.update("UPDATE stock_lot SET on_hand = on_hand + 1 WHERE item_id = ?", milk);

        assertThat(reconcileService.mismatches(owner.storeId())).extracting(LedgerMismatch::kind)
                .containsExactlyInAnyOrder("LOT_SUM", "LOT_LEDGER");
    }
}
