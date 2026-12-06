package com.stockledger.domain.item.policy;

import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createMember;
import static com.stockledger.support.TestFixtures.createSupplier;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.putJson;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class StockPolicyIntegrationTest {

    @Autowired MockMvc mvc;

    Owner owner;
    Long itemId;
    Long warehouseId;
    Long supplierId;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        itemId = createItem(mvc, owner.token(), "BEAN-001", "원두");
        warehouseId = createWarehouse(mvc, owner.token(), "중앙창고");
        supplierId = createSupplier(mvc, owner.token(), "원두상사");
    }

    private String url(Long item, Long warehouse) {
        return "/api/items/" + item + "/policies/" + warehouse;
    }

    private Map<String, Object> body(Long supplier, Object safety, Object reorder) {
        return Map.of("supplierId", supplier, "safetyStock", safety, "reorderQty", reorder);
    }

    @Test
    void 정책_생성_후_재설정하면_갱신된다() throws Exception {
        putJson(mvc, owner.token(), url(itemId, warehouseId), body(supplierId, 5, 10), 200);
        JsonNode res = putJson(mvc, owner.token(), url(itemId, warehouseId), body(supplierId, "2.500", "7.25"), 200);
        assertThat(res.get("safetyStock").decimalValue()).isEqualByComparingTo(new BigDecimal("2.5"));

        JsonNode list = getJson(mvc, owner.token(), "/api/items/" + itemId + "/policies", 200);
        assertThat(list).hasSize(1);
        JsonNode p = list.get(0);
        assertThat(p.get("warehouseId").asLong()).isEqualTo(warehouseId);
        assertThat(p.get("warehouseName").asText()).isEqualTo("중앙창고");
        assertThat(p.get("supplierName").asText()).isEqualTo("원두상사");
        assertThat(p.get("safetyStock").decimalValue()).isEqualByComparingTo(new BigDecimal("2.5"));
        assertThat(p.get("reorderQty").decimalValue()).isEqualByComparingTo(new BigDecimal("7.25"));
    }

    @Test
    void 다른_매장_창고나_공급처를_넣으면_404() throws Exception {
        Owner other = signup(mvc);
        Long otherWarehouse = createWarehouse(mvc, other.token(), "남의창고");
        Long otherSupplier = createSupplier(mvc, other.token(), "남의공급처");

        assertThat(putJson(mvc, owner.token(), url(itemId, otherWarehouse), body(supplierId, 1, 1), 404)
                .get("code").asText()).isEqualTo("WAREHOUSE_NOT_FOUND");
        assertThat(putJson(mvc, owner.token(), url(itemId, warehouseId), body(otherSupplier, 1, 1), 404)
                .get("code").asText()).isEqualTo("SUPPLIER_NOT_FOUND");
    }

    @Test
    void 다른_매장_품목의_정책_조회_설정은_404() throws Exception {
        Owner other = signup(mvc);
        assertThat(getJson(mvc, other.token(), "/api/items/" + itemId + "/policies", 404)
                .get("code").asText()).isEqualTo("ITEM_NOT_FOUND");
        Long w = createWarehouse(mvc, other.token(), "w");
        Long s = createSupplier(mvc, other.token(), "s");
        putJson(mvc, other.token(), url(itemId, w), body(s, 1, 1), 404);
    }

    @Test
    void 수량_검증_400() throws Exception {
        putJson(mvc, owner.token(), url(itemId, warehouseId), body(supplierId, -1, 1), 400);
        putJson(mvc, owner.token(), url(itemId, warehouseId), body(supplierId, 1, 0), 400);
        putJson(mvc, owner.token(), url(itemId, warehouseId), body(supplierId, "1.2345", 1), 400);
        putJson(mvc, owner.token(), url(itemId, warehouseId), Map.of("safetyStock", 1, "reorderQty", 1), 400);
    }

    @Test
    void staff_정책_설정은_403_조회는_200() throws Exception {
        String staff = createMember(mvc, owner.token(), "STAFF");
        putJson(mvc, staff, url(itemId, warehouseId), body(supplierId, 1, 1), 403);
        getJson(mvc, staff, "/api/items/" + itemId + "/policies", 200);
    }
}
