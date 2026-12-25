package com.stockledger.domain.transfer;

import static com.stockledger.domain.stock.LotTestSupport.TODAY;
import static com.stockledger.domain.stock.LotTestSupport.body;
import static com.stockledger.domain.stock.LotTestSupport.createLotItem;
import static com.stockledger.domain.stock.LotTestSupport.lotId;
import static com.stockledger.domain.stock.LotTestSupport.lotQty;
import static com.stockledger.domain.stock.LotTestSupport.lotSum;
import static com.stockledger.domain.stock.LotTestSupport.onHand;
import static com.stockledger.domain.stock.LotTestSupport.returnIn;
import static com.stockledger.domain.transfer.TransferFixtures.action;
import static com.stockledger.domain.transfer.TransferFixtures.dec;
import static com.stockledger.domain.transfer.TransferFixtures.request;
import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.openStock;
import static com.stockledger.support.TestFixtures.postWithKey;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.domain.report.LedgerReconcileService;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** 유통기한 관리 품목의 재고 이동. 모든 테스트 끝에 로트·잔액·원장 정합성을 확인한다. */
@IntegrationTest
class TransferLotIntegrationTest {

    static final LocalDate D2 = TODAY.plusDays(2);
    static final LocalDate D9 = TODAY.plusDays(9);
    static final LocalDate YESTERDAY = TODAY.minusDays(1);

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired LedgerReconcileService reconcile;

    Owner owner;
    long main;
    long branch;
    long milk;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        main = createWarehouse(mvc, owner.token(), "본점");
        branch = createWarehouse(mvc, owner.token(), "지점");
        milk = createLotItem(mvc, owner.token(), "MILK", "우유");
    }

    @AfterEach
    void 정합성() {
        assertThat(reconcile.mismatches(owner.storeId())).isEmpty();
    }

    private void in(long wh, Object qty, LocalDate d) throws Exception {
        returnIn(mvc, owner.token(), milk, wh, qty, d);
    }

    private long requested(Object qty) throws Exception {
        return request(mvc, owner.token(), 201, main, branch, milk, qty).get("id").asLong();
    }

    private JsonNode ship(long id, int status) throws Exception {
        return action(mvc, owner.token(), id, "ship", status);
    }

    private static Map<String, Object> line(JsonNode detail, int index, Object qty, LocalDate d) {
        Map<String, Object> m = new HashMap<>();
        m.put("lineId", detail.get("lines").get(index).get("lineId").asLong());
        m.put("receivedQty", qty);
        if (d != null) {
            m.put("expiresOn", d.toString());
        }
        return m;
    }

    private JsonNode receive(long id, int status, List<Map<String, Object>> lines) throws Exception {
        return postWithKey(mvc, owner.token(), "/api/transfers/" + id + "/receive", Map.of("lines", lines), newKey(),
                status);
    }

    private BigDecimal lot(long wh, LocalDate d) {
        return lotQty(jdbc, milk, wh, d);
    }

    private BigDecimal balance(String column, long wh) {
        return jdbc.queryForObject("SELECT " + column + " FROM stock_balance WHERE item_id = ? AND warehouse_id = ?",
                BigDecimal.class, milk, wh);
    }

    private String status(long id) {
        return jdbc.queryForObject("SELECT status FROM transfer WHERE id = ?", String.class, id);
    }

    @Test
    void 출발은_빠른_날짜부터_나눠_싣는다() throws Exception {
        in(main, 10, D9);
        in(main, 2, D2);
        JsonNode requested = request(mvc, owner.token(), 201, main, branch, milk, 5);
        assertThat(requested.get("lines").get(0).get("lotTracked").asBoolean()).isTrue();
        assertThat(requested.get("lines").get(0).get("unit").asText()).isEqualTo("개");
        assertThat(requested.get("lines").get(0).get("lots")).isEmpty();

        JsonNode lots = ship(requested.get("id").asLong(), 200).get("lines").get(0).get("lots");

        assertThat(lots).hasSize(2);
        assertThat(lots.get(0).get("expiresOn").asText()).isEqualTo(D2.toString());
        assertThat(dec(lots.get(0), "qty")).isEqualByComparingTo("2");
        assertThat(lots.get(1).get("expiresOn").asText()).isEqualTo(D9.toString());
        assertThat(dec(lots.get(1), "qty")).isEqualByComparingTo("3");
        assertThat(lots.get(1).get("receivedQty").isNull()).isTrue();
        assertThat(lot(main, D2)).isEqualByComparingTo("0");
        assertThat(lot(main, D9)).isEqualByComparingTo("7");
        assertThat(balance("allocated", main)).isEqualByComparingTo("0");
        assertThat(balance("in_transit", branch)).isEqualByComparingTo("5");
        assertThat(lotSum(jdbc, milk, branch)).isEqualByComparingTo("0");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM stock_ledger WHERE item_id = ? AND type = 'TRANSFER_OUT'",
                Integer.class, milk)).isEqualTo(2);
    }

    @Test
    void 도착은_같은_날짜로_들어가고_손실은_그_날짜에서() throws Exception {
        in(main, 2, D2);
        in(main, 10, D9);
        long id = requested(5);
        JsonNode shipped = ship(id, 200);

        JsonNode line = receive(id, 200, List.of(line(shipped, 0, 2, D9), line(shipped, 0, 2, D2)))
                .get("lines").get(0);

        assertThat(dec(line, "receivedQty")).isEqualByComparingTo("4");
        assertThat(dec(line, "lostQty")).isEqualByComparingTo("1");
        assertThat(dec(line.get("lots").get(0), "lostQty")).isEqualByComparingTo("0");
        assertThat(dec(line.get("lots").get(1), "lostQty")).isEqualByComparingTo("1");
        assertThat(lot(branch, D2)).isEqualByComparingTo("2");
        assertThat(lot(branch, D9)).isEqualByComparingTo("2");
        assertThat(balance("in_transit", branch)).isEqualByComparingTo("0");
        assertThat(jdbc.queryForObject("SELECT SUM(qty) FROM stock_ledger WHERE lot_id = ? AND reason = 'TRANSIT_LOSS'",
                BigDecimal.class, lotId(jdbc, milk, branch, D9))).isEqualByComparingTo("-1");
        assertThat(getJson(mvc, owner.token(), "/api/transfers", 200).get("content").get(0).get("hasLoss").asBoolean())
                .isTrue();
    }

    @Test
    void 도착_창고에_같은_날짜가_있으면_합친다() throws Exception {
        in(branch, 4, D9);
        in(main, 3, D9);
        long id = requested(3);
        receive(id, 200, List.of(line(ship(id, 200), 0, 2, D9)));
        assertThat(lot(branch, D9)).isEqualByComparingTo("6");
    }

    @Test
    void 지난_로트는_싣지_않는다() throws Exception {
        in(main, 5, YESTERDAY);
        in(main, 5, D9);
        ship(requested(5), 200);
        assertThat(lot(main, YESTERDAY)).isEqualByComparingTo("5");
        assertThat(lot(main, D9)).isEqualByComparingTo("0");
    }

    @Test
    void 지난_재고뿐이면_요청_409() throws Exception {
        in(main, 5, YESTERDAY);
        assertThat(request(mvc, owner.token(), 409, main, branch, milk, 1).get("code").asText())
                .isEqualTo("EXPIRED_STOCK_ONLY");
        assertThat(balance("allocated", main)).isEqualByComparingTo("0");
        assertThat(request(mvc, owner.token(), 409, main, branch, milk, 6).get("code").asText())
                .isEqualTo("INSUFFICIENT_STOCK");
    }

    @Test
    void 요청_뒤_날짜가_지나면_출발_409_전부_롤백() throws Exception {
        in(main, 5, D2);
        long id = requested(5);
        jdbc.update("UPDATE stock_lot SET expires_on = ? WHERE item_id = ?", YESTERDAY, milk);

        assertThat(ship(id, 409).get("code").asText()).isEqualTo("EXPIRED_STOCK_ONLY");

        assertThat(status(id)).isEqualTo("REQUESTED");
        assertThat(balance("on_hand", main)).isEqualByComparingTo("5");
        assertThat(balance("allocated", main)).isEqualByComparingTo("5");
        // 할당이 남아 있으면 폐기할 가용이 없다 → 취소하면 폐기할 수 있다
        Map<String, Object> dispose = body(milk, main, 5, "reason", "EXPIRED");
        postWithKey(mvc, owner.token(), "/api/disposals", dispose, newKey(), 409);
        action(mvc, owner.token(), id, "cancel", 200);
        postWithKey(mvc, owner.token(), "/api/disposals", dispose, newKey(), 201);
    }

    @Test
    void 잡아_둔_만큼은_출고_409() throws Exception {
        in(main, 5, YESTERDAY);
        in(main, 5, D9);
        long id = requested(3);
        JsonNode res = postWithKey(mvc, owner.token(), "/api/issues", body(milk, main, 3, "purpose", "SALE"), newKey(),
                409);
        assertThat(res.get("code").asText()).isEqualTo("EXPIRED_STOCK_ONLY");
        postWithKey(mvc, owner.token(), "/api/issues", body(milk, main, 2, "purpose", "SALE"), newKey(), 201);
        ship(id, 200);
        assertThat(lot(main, D9)).isEqualByComparingTo("0");
    }

    @Test
    void 폐기는_잡아_둔_재고_검사를_안_한다() throws Exception {
        in(main, 5, YESTERDAY);
        in(main, 5, D9);
        requested(3);
        postWithKey(mvc, owner.token(), "/api/disposals",
                body(milk, main, 5, "reason", "DAMAGED", "lotId", lotId(jdbc, milk, main, D9)), newKey(), 201);
        assertThat(lot(main, D9)).isEqualByComparingTo("0");
    }

    @Test
    void 이동_중에_날짜가_지나도_도착() throws Exception {
        in(main, 3, D2);
        long id = requested(3);
        JsonNode shipped = ship(id, 200);
        jdbc.update("UPDATE transfer_line_lot SET expires_on = ? WHERE expires_on = ? AND transfer_line_id = ?",
                YESTERDAY, D2, shipped.get("lines").get(0).get("lineId").asLong());
        receive(id, 200, List.of(line(shipped, 0, 3, YESTERDAY)));
        assertThat(lot(branch, YESTERDAY)).isEqualByComparingTo("3");
    }

    @Test
    void 도착_입력_오류() throws Exception {
        in(main, 2, D2);
        in(main, 3, D9);
        long cup = createItem(mvc, owner.token(), "CUP", "컵");
        openStock(mvc, owner.token(), cup, main, "5");
        long id = request(mvc, owner.token(), 201, main, branch, milk, 5, cup, 1).get("id").asLong();
        JsonNode s = ship(id, 200);
        Map<String, Object> cupLine = line(s, 1, 1, null);
        Map<String, Object> d2 = line(s, 0, 2, D2);
        Map<String, Object> d9 = line(s, 0, 3, D9);

        assertThat(code(id, line(s, 0, 5, null), cupLine)).isEqualTo("EXPIRY_REQUIRED");
        assertThat(code(id, d2, cupLine)).isEqualTo("INVALID_INPUT");
        assertThat(code(id, d2, d9, d9, cupLine)).isEqualTo("INVALID_INPUT");
        assertThat(code(id, d2, d9, line(s, 0, 1, YESTERDAY), cupLine)).isEqualTo("INVALID_INPUT");
        assertThat(code(id, line(s, 0, 3, D2), d9, cupLine)).isEqualTo("RECEIVED_EXCEEDS_SHIPPED");
        assertThat(code(id, d2, d9, line(s, 1, 1, D9))).isEqualTo("INVALID_INPUT");
        assertThat(code(id, d2, d9)).isEqualTo("INVALID_INPUT");
        assertThat(status(id)).isEqualTo("SHIPPED");
        receive(id, 200, List.of(d2, d9, cupLine));
        assertThat(receive(id, 409, List.of(d2, d9, cupLine)).get("code").asText())
                .isEqualTo("INVALID_TRANSFER_STATUS");
    }

    @SafeVarargs
    private String code(long id, Map<String, Object>... lines) throws Exception {
        return receive(id, 400, List.of(lines)).get("code").asText();
    }

    @Test
    void 취소하면_로트는_그대로_할당만_풀린다() throws Exception {
        in(main, 5, D2);
        long id = requested(5);
        action(mvc, owner.token(), id, "cancel", 200);
        assertThat(balance("allocated", main)).isEqualByComparingTo("0");
        assertThat(lot(main, D2)).isEqualByComparingTo("5");
        assertThat(onHand(jdbc, milk, main)).isEqualByComparingTo("5");
    }

    @Test
    void 날짜로_나뉘어_도착_줄이_500개를_넘어도_된다() throws Exception {
        List<Object> itemAndQty = new ArrayList<>();
        List<Long> items = new ArrayList<>();
        for (int i = 0; i < 84; i++) {
            items.add(createLotItem(mvc, owner.token(), "L" + i, "품목" + i));
            itemAndQty.addAll(List.of(items.get(i), 6));
        }
        for (int d = 1; d <= 6; d++) {
            String expiresOn = TODAY.plusDays(d).toString();
            List<Map<String, Object>> lines = items.stream()
                    .map(item -> Map.<String, Object>of("itemId", item, "qty", 1, "expiresOn", expiresOn)).toList();
            postWithKey(mvc, owner.token(), "/api/returns/batch",
                    Map.of("warehouseId", main, "memo", "준비", "lines", lines), newKey(), 201);
        }
        long id = request(mvc, owner.token(), 201, main, branch, itemAndQty.toArray()).get("id").asLong();
        JsonNode shipped = ship(id, 200);
        List<Map<String, Object>> lines = new ArrayList<>();
        for (int i = 0; i < 84; i++) {
            for (int d = 1; d <= 6; d++) {
                lines.add(line(shipped, i, 1, TODAY.plusDays(d)));
            }
        }
        assertThat(receive(id, 200, lines).get("status").asText()).isEqualTo("RECEIVED");
    }
}
