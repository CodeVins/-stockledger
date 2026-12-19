package com.stockledger.domain.stock;

import static com.stockledger.domain.stock.LotTestSupport.TODAY;
import static com.stockledger.domain.stock.LotTestSupport.body;
import static com.stockledger.domain.stock.LotTestSupport.createLotItem;
import static com.stockledger.domain.stock.LotTestSupport.lotId;
import static com.stockledger.domain.stock.LotTestSupport.lotQty;
import static com.stockledger.domain.stock.LotTestSupport.lotSum;
import static com.stockledger.domain.stock.LotTestSupport.onHand;
import static com.stockledger.domain.stock.LotTestSupport.returnIn;
import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.postWithKey;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class StockLotIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    Owner owner;
    long x; // 관리 품목
    long y; // 관리 안 하는 품목
    long wh;
    final LocalDate early = TODAY.plusDays(5);
    final LocalDate late = TODAY.plusDays(10);
    final LocalDate yesterday = TODAY.minusDays(1);

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        x = createLotItem(mvc, owner.token(), "MILK", "우유");
        y = createItem(mvc, owner.token(), "CUP", "컵");
        wh = createWarehouse(mvc, owner.token(), "1호점");
    }

    private JsonNode post(String url, Map<String, Object> body, int status) throws Exception {
        return postWithKey(mvc, owner.token(), url, body, newKey(), status);
    }

    private int ledgerRows(String type) {
        return jdbc.queryForObject("SELECT count(*) FROM stock_ledger WHERE item_id = ? AND type = ?",
                Integer.class, x, type);
    }

    private void assertLotsMatchBalance() {
        assertThat(lotSum(jdbc, x, wh)).isEqualByComparingTo(onHand(jdbc, x, wh));
    }

    @Test
    void 초기재고_날짜_없으면_400() throws Exception {
        JsonNode res = post("/api/stocks/opening", body(x, wh, 5), 400);
        assertThat(res.get("code").asText()).isEqualTo("EXPIRY_REQUIRED");
    }

    @Test
    void 초기재고_날짜로_로트_하나() throws Exception {
        JsonNode res = post("/api/stocks/opening", body(x, wh, 5, "expiresOn", late.toString()), 201);
        assertThat(res.get("lots").get(0).get("expiresOn").asText()).isEqualTo(late.toString());
        assertThat(lotQty(jdbc, x, wh, late)).isEqualByComparingTo("5");
        assertLotsMatchBalance();
    }

    @Test
    void 비관리_품목에_날짜_주면_400() throws Exception {
        JsonNode res = post("/api/stocks/opening", body(y, wh, 5, "expiresOn", late.toString()), 400);
        assertThat(res.get("code").asText()).isEqualTo("INVALID_INPUT");
    }

    @Test
    void 비관리_품목은_그대로_lots_빈_목록() throws Exception {
        JsonNode res = post("/api/stocks/opening", body(y, wh, 5), 201);
        assertThat(res.get("lots")).isEmpty();
    }

    @Test
    void 반품_두_날짜_로트_2개() throws Exception {
        returnIn(mvc, owner.token(), x, wh, 3, early);
        returnIn(mvc, owner.token(), x, wh, 2, late);
        assertThat(lotQty(jdbc, x, wh, early)).isEqualByComparingTo("3");
        assertThat(lotQty(jdbc, x, wh, late)).isEqualByComparingTo("2");
        assertLotsMatchBalance();
    }

    @Test
    void 출고가_두_로트에_걸침() throws Exception {
        returnIn(mvc, owner.token(), x, wh, 3, early);
        returnIn(mvc, owner.token(), x, wh, 2, late);

        JsonNode res = post("/api/issues", body(x, wh, 4, "purpose", "SALE"), 201);

        JsonNode lots = res.get("lots");
        assertThat(lots).hasSize(2);
        assertThat(lots.get(0).get("expiresOn").asText()).isEqualTo(early.toString());
        assertThat(lots.get(0).get("qty").decimalValue()).isEqualByComparingTo("-3");
        assertThat(lots.get(1).get("expiresOn").asText()).isEqualTo(late.toString());
        assertThat(lots.get(1).get("qty").decimalValue()).isEqualByComparingTo("-1");
        assertThat(ledgerRows("ISSUE")).isEqualTo(2);
        Long firstLedgerLot = jdbc.queryForObject("SELECT lot_id FROM stock_ledger WHERE id = ?", Long.class,
                res.get("ledgerId").asLong());
        assertThat(firstLedgerLot).isEqualTo(lotId(jdbc, x, wh, early));
        assertThat(res.get("available").decimalValue()).isEqualByComparingTo("1");
        assertLotsMatchBalance();
    }

    @Test
    void 지난_로트_건너뛰고_출고() throws Exception {
        returnIn(mvc, owner.token(), x, wh, 2, yesterday);
        returnIn(mvc, owner.token(), x, wh, 3, late);

        post("/api/issues", body(x, wh, 2, "purpose", "SALE"), 201);

        assertThat(lotQty(jdbc, x, wh, yesterday)).isEqualByComparingTo("2");
        assertThat(lotQty(jdbc, x, wh, late)).isEqualByComparingTo("1");
    }

    @Test
    void 오늘_날짜_로트는_출고_가능() throws Exception {
        returnIn(mvc, owner.token(), x, wh, 2, TODAY);
        post("/api/issues", body(x, wh, 2, "purpose", "SALE"), 201);
    }

    @Test
    void 지난_로트만_있으면_출고_409_잔액_그대로() throws Exception {
        returnIn(mvc, owner.token(), x, wh, 5, yesterday);

        JsonNode res = post("/api/issues", body(x, wh, 1, "purpose", "SALE"), 409);

        assertThat(res.get("code").asText()).isEqualTo("EXPIRED_STOCK_ONLY");
        assertThat(onHand(jdbc, x, wh)).isEqualByComparingTo("5");
        assertThat(lotQty(jdbc, x, wh, yesterday)).isEqualByComparingTo("5");
        assertThat(ledgerRows("ISSUE")).isZero();
    }

    @Test
    void 전체로도_모자라면_INSUFFICIENT_STOCK() throws Exception {
        returnIn(mvc, owner.token(), x, wh, 1, late);
        JsonNode res = post("/api/issues", body(x, wh, 2, "purpose", "SALE"), 409);
        assertThat(res.get("code").asText()).isEqualTo("INSUFFICIENT_STOCK");
    }

    @Test
    void 폐기_로트_지정() throws Exception {
        returnIn(mvc, owner.token(), x, wh, 3, early);
        returnIn(mvc, owner.token(), x, wh, 2, late);

        post("/api/disposals", body(x, wh, 1, "reason", "DAMAGED", "lotId", lotId(jdbc, x, wh, late)), 201);

        assertThat(lotQty(jdbc, x, wh, early)).isEqualByComparingTo("3");
        assertThat(lotQty(jdbc, x, wh, late)).isEqualByComparingTo("1");
        assertLotsMatchBalance();
    }

    @Test
    void 폐기_지정_로트가_모자라면_409() throws Exception {
        returnIn(mvc, owner.token(), x, wh, 3, early);
        returnIn(mvc, owner.token(), x, wh, 1, late);
        JsonNode res = post("/api/disposals",
                body(x, wh, 2, "reason", "DAMAGED", "lotId", lotId(jdbc, x, wh, late)), 409);
        assertThat(res.get("code").asText()).isEqualTo("INSUFFICIENT_STOCK");
        assertThat(onHand(jdbc, x, wh)).isEqualByComparingTo("4");
    }

    @Test
    void 폐기_자동은_지난_로트부터() throws Exception {
        returnIn(mvc, owner.token(), x, wh, 2, yesterday);
        returnIn(mvc, owner.token(), x, wh, 3, late);

        post("/api/disposals", body(x, wh, 3, "reason", "EXPIRED"), 201);

        assertThat(lotQty(jdbc, x, wh, yesterday)).isEqualByComparingTo("0");
        assertThat(lotQty(jdbc, x, wh, late)).isEqualByComparingTo("2");
    }

    @Test
    void 남의_로트_id면_404() throws Exception {
        long other = createLotItem(mvc, owner.token(), "EGG", "계란");
        returnIn(mvc, owner.token(), other, wh, 3, late);
        returnIn(mvc, owner.token(), x, wh, 3, late);
        JsonNode res = post("/api/disposals",
                body(x, wh, 1, "reason", "DAMAGED", "lotId", lotId(jdbc, other, wh, late)), 404);
        assertThat(res.get("code").asText()).isEqualTo("LOT_NOT_FOUND");
    }

    @Test
    void 출고에_로트_지정하면_400() throws Exception {
        returnIn(mvc, owner.token(), x, wh, 3, late);
        post("/api/issues", body(x, wh, 1, "purpose", "SALE", "lotId", lotId(jdbc, x, wh, late)), 400);
    }

    @Test
    void 정정은_원래_로트로() throws Exception {
        returnIn(mvc, owner.token(), x, wh, 3, early);
        returnIn(mvc, owner.token(), x, wh, 2, late);
        post("/api/issues", body(x, wh, 4, "purpose", "SALE"), 201);
        long second = jdbc.queryForObject(
                "SELECT id FROM stock_ledger WHERE item_id = ? AND type = 'ISSUE' AND lot_id = ?", Long.class,
                x, lotId(jdbc, x, wh, late));

        post("/api/ledger/" + second + "/reverse", Map.of(), 201);

        assertThat(lotQty(jdbc, x, wh, early)).isEqualByComparingTo("0");
        assertThat(lotQty(jdbc, x, wh, late)).isEqualByComparingTo("2");
        assertLotsMatchBalance();
    }

    @Test
    void 반품_정정은_그_로트에서_뺌() throws Exception {
        long id = returnIn(mvc, owner.token(), x, wh, 3, early).get("ledgerId").asLong();
        returnIn(mvc, owner.token(), x, wh, 2, late);
        post("/api/ledger/" + id + "/reverse", Map.of(), 201);
        assertThat(lotQty(jdbc, x, wh, early)).isEqualByComparingTo("0");
        assertThat(lotQty(jdbc, x, wh, late)).isEqualByComparingTo("2");
    }

    @Test
    void 일괄_폐기_같은_품목_다른_로트_허용() throws Exception {
        returnIn(mvc, owner.token(), x, wh, 3, early);
        returnIn(mvc, owner.token(), x, wh, 2, late);
        post("/api/disposals/batch", Map.of("warehouseId", wh, "reason", "DAMAGED", "lines", List.of(
                Map.of("itemId", x, "qty", 1, "lotId", lotId(jdbc, x, wh, early)),
                Map.of("itemId", x, "qty", 1, "lotId", lotId(jdbc, x, wh, late)))), 201);
        assertThat(onHand(jdbc, x, wh)).isEqualByComparingTo("3");
        assertLotsMatchBalance();
    }

    @Test
    void 일괄_폐기_같은_로트_두_번은_400() throws Exception {
        returnIn(mvc, owner.token(), x, wh, 3, early);
        long lot = lotId(jdbc, x, wh, early);
        post("/api/disposals/batch", Map.of("warehouseId", wh, "reason", "DAMAGED", "lines", List.of(
                Map.of("itemId", x, "qty", 1, "lotId", lot), Map.of("itemId", x, "qty", 1, "lotId", lot))), 400);
    }

    @Test
    void 일괄_반품_줄마다_날짜() throws Exception {
        post("/api/returns/batch", Map.of("warehouseId", wh, "memo", "반품", "lines", List.of(
                Map.of("itemId", x, "qty", 2, "expiresOn", late.toString()),
                Map.of("itemId", y, "qty", 1))), 201);
        assertThat(lotQty(jdbc, x, wh, late)).isEqualByComparingTo("2");
    }

    @Test
    void 일괄_출고_한_줄이_지난_재고뿐이면_전부_롤백() throws Exception {
        returnIn(mvc, owner.token(), x, wh, 5, yesterday);
        post("/api/stocks/opening", body(y, wh, 5), 201);

        JsonNode res = post("/api/issues/batch", Map.of("warehouseId", wh, "purpose", "SALE", "lines", List.of(
                Map.of("itemId", y, "qty", 1), Map.of("itemId", x, "qty", 1))), 409);

        assertThat(res.get("code").asText()).isEqualTo("EXPIRED_STOCK_ONLY");
        assertThat(res.get("message").asText()).startsWith("우유: ");
        assertThat(onHand(jdbc, y, wh)).isEqualByComparingTo("5");
        assertThat(onHand(jdbc, x, wh)).isEqualByComparingTo("5");
    }
}
