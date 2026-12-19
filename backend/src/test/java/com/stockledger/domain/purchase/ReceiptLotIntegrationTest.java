package com.stockledger.domain.purchase;

import static com.stockledger.support.TestFixtures.createSupplier;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.postWithKey;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class ReceiptLotIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));
    final LocalDate a = TODAY.plusDays(7);
    final LocalDate b = TODAY.plusDays(14);

    Owner owner;
    long wh;
    long milk;
    long poId;
    long line;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        long supplier = createSupplier(mvc, owner.token(), "우유상사");
        wh = createWarehouse(mvc, owner.token(), "본점");
        milk = postJson(mvc, owner.token(), "/api/items",
                Map.of("sku", "MILK", "name", "우유", "unit", "팩", "lotTracked", true), 201).get("id").asLong();
        JsonNode po = postJson(mvc, owner.token(), "/api/purchase-orders", Map.of("supplierId", supplier,
                "warehouseId", wh, "lines", List.of(Map.of("itemId", milk, "qty", "10"))), 201);
        poId = po.get("id").asLong();
        line = po.get("lines").get(0).get("lineId").asLong();
        postJson(mvc, owner.token(), "/api/purchase-orders/" + poId + "/confirm", Map.of(), 200);
    }

    private JsonNode receive(List<Map<String, Object>> lines, int status) throws Exception {
        return postWithKey(mvc, owner.token(), "/api/purchase-orders/" + poId + "/receipts",
                Map.of("lines", lines), newKey(), status);
    }

    private BigDecimal lot(LocalDate d) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(on_hand), 0) FROM stock_lot WHERE item_id = ? AND expires_on = ?",
                BigDecimal.class, milk, d);
    }

    @Test
    void 입고_날짜_다르게_같은_줄_두_번() throws Exception {
        receive(List.of(Map.of("lineId", line, "qty", 6, "expiresOn", a.toString()),
                Map.of("lineId", line, "qty", 4, "expiresOn", b.toString())), 201);

        assertThat(lot(a)).isEqualByComparingTo("6");
        assertThat(lot(b)).isEqualByComparingTo("4");
        assertThat(jdbc.queryForObject("SELECT received_qty FROM purchase_order_line WHERE id = ?", BigDecimal.class,
                line)).isEqualByComparingTo("10");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM stock_ledger WHERE item_id = ? AND lot_id IS NOT NULL",
                Integer.class, milk)).isEqualTo(2);
    }

    @Test
    void 발주서_줄에_관리_여부() throws Exception {
        JsonNode po = com.stockledger.support.TestFixtures.getJson(mvc, owner.token(), "/api/purchase-orders/" + poId, 200);
        assertThat(po.get("lines").get(0).get("lotTracked").asBoolean()).isTrue();
    }

    @Test
    void 관리_품목_입고_날짜_없으면_400() throws Exception {
        JsonNode res = receive(List.of(Map.of("lineId", line, "qty", 6)), 400);
        assertThat(res.get("code").asText()).isEqualTo("EXPIRY_REQUIRED");
        assertThat(jdbc.queryForObject("SELECT received_qty FROM purchase_order_line WHERE id = ?", BigDecimal.class,
                line)).isEqualByComparingTo("0");
    }

    @Test
    void 공급처_반품은_빠른_로트부터() throws Exception {
        receive(List.of(Map.of("lineId", line, "qty", 6, "expiresOn", b.toString()),
                Map.of("lineId", line, "qty", 4, "expiresOn", a.toString())), 201);

        postWithKey(mvc, owner.token(), "/api/purchase-orders/" + poId + "/returns",
                Map.of("lineId", line, "qty", 5, "memo", "파손"), newKey(), 201);

        assertThat(lot(a)).isEqualByComparingTo("0");
        assertThat(lot(b)).isEqualByComparingTo("5");
    }
}
