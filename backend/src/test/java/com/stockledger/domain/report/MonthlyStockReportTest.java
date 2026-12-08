package com.stockledger.domain.report;

import static com.stockledger.domain.report.ReportFixtures.insertLedger;
import static com.stockledger.domain.report.ReportFixtures.kst;
import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createMember;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.domain.purchase.PurchaseOrderService;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.YearMonth;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class MonthlyStockReportTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired MonthlyCloseService closeService;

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
    }

    private long ledger(long item, long wh, String type, String reason, String qty, Instant at) {
        return insertLedger(jdbc, owner.storeId(), owner.memberId(), item, wh, type, reason, qty, at);
    }

    private JsonNode report(String month) throws Exception {
        return getJson(mvc, owner.token(), "/api/reports/monthly-stock?month=" + month, 200);
    }

    private JsonNode row(JsonNode rows, long item, long wh) {
        for (JsonNode r : rows) {
            if (r.get("itemId").asLong() == item && r.get("warehouseId").asLong() == wh) {
                return r;
            }
        }
        return null;
    }

    private static void assertQty(JsonNode r, String field, String expected) {
        assertThat(r.get(field).decimalValue()).as(field).isEqualByComparingTo(expected);
    }

    /** 9월 초기재고 10, 10월에 유형별 변동. */
    private void octoberData() {
        ledger(bean, main, "ADJUSTMENT", "OPENING", "10", kst(2026, 9, 10));
        ledger(bean, main, "RECEIPT", null, "5", kst(2026, 10, 2));
        ledger(bean, main, "ISSUE", "SALE", "-2", kst(2026, 10, 3));
        ledger(bean, main, "RETURN_IN", null, "1", kst(2026, 10, 4));
        ledger(bean, main, "RETURN_OUT", null, "-1", kst(2026, 10, 5));
        ledger(bean, main, "DISPOSAL", "DAMAGED", "-0.5", kst(2026, 10, 6));
        ledger(bean, main, "TRANSFER_OUT", null, "-3", kst(2026, 10, 7));
        ledger(bean, main, "ADJUSTMENT", "TRANSIT_LOSS", "-0.5", kst(2026, 10, 8));
    }

    @Test
    void 유형별_열과_기초_기말() throws Exception {
        octoberData();
        JsonNode r = row(report("2026-10"), bean, main);
        assertQty(r, "opening", "10");
        assertQty(r, "receipt", "5");
        assertQty(r, "returnIn", "1");
        assertQty(r, "transferIn", "0");
        assertQty(r, "issue", "2");
        assertQty(r, "returnOut", "1");
        assertQty(r, "disposal", "0.5");
        assertQty(r, "transferOut", "3");
        assertQty(r, "adjustment", "-0.5");
        assertQty(r, "closing", "9");
        assertQty(r, "inTransit", "0");
        assertThat(r.get("sku").asText()).isEqualTo("BEAN");
        assertThat(r.get("itemName").asText()).isEqualTo("원두");
        assertThat(r.get("unit").asText()).isEqualTo("kg");
        assertThat(r.get("warehouseName").asText()).isEqualTo("본점");
    }

    @Test
    void 지난달_기록을_이번달에_정정하면_유형열이_순합계() throws Exception {
        ledger(bean, main, "RECEIPT", null, "10", kst(2026, 9, 1));
        long issued = ledger(bean, main, "ISSUE", "SALE", "-4", kst(2026, 9, 2));
        insertLedger(jdbc, owner.storeId(), owner.memberId(), bean, main, "ISSUE", "CORRECTION", "4",
                kst(2026, 10, 2), issued);
        JsonNode r = row(report("2026-10"), bean, main);
        assertQty(r, "opening", "6");
        assertQty(r, "issue", "-4");
        assertQty(r, "closing", "10");
    }

    @Test
    void 월경계_정각_기록은_새달() throws Exception {
        ledger(bean, main, "RECEIPT", null, "3", kst(2026, 10, 2));
        ledger(bean, main, "RECEIPT", null, "1", kst(2026, 11, 1, 0, 0));
        assertQty(row(report("2026-10"), bean, main), "receipt", "3");
        JsonNode nov = row(report("2026-11"), bean, main);
        assertQty(nov, "opening", "3");
        assertQty(nov, "receipt", "1");
    }

    @Test
    void 월을_넘긴_이동은_기말_이동중으로() throws Exception {
        ledger(bean, main, "ADJUSTMENT", "OPENING", "10", kst(2026, 9, 10));
        long t = jdbc.queryForObject("""
                INSERT INTO transfer(store_id, from_warehouse_id, to_warehouse_id, status, requested_by, requested_at,
                                     shipped_by, shipped_at, received_by, received_at)
                VALUES (?, ?, ?, 'RECEIVED', ?, ?, ?, ?, ?, ?) RETURNING id
                """, Long.class, owner.storeId(), main, branch, owner.memberId(), Timestamp.from(kst(2026, 10, 29)),
                owner.memberId(), Timestamp.from(kst(2026, 10, 30)), owner.memberId(),
                Timestamp.from(kst(2026, 11, 2)));
        jdbc.update("INSERT INTO transfer_line(transfer_id, item_id, qty, received_qty, lost_qty) VALUES (?, ?, 3, 3, 0)",
                t, bean);
        ledger(bean, main, "TRANSFER_OUT", null, "-3", kst(2026, 10, 30));
        ledger(bean, branch, "TRANSFER_IN", null, "3", kst(2026, 11, 2));

        JsonNode oct = report("2026-10");
        assertQty(row(oct, bean, main), "transferOut", "3");
        JsonNode octBranch = row(oct, bean, branch);
        assertQty(octBranch, "closing", "0");
        assertQty(octBranch, "inTransit", "3");

        JsonNode nov = row(report("2026-11"), bean, branch);
        assertQty(nov, "transferIn", "3");
        assertQty(nov, "inTransit", "0");
        assertQty(nov, "closing", "3");
    }

    @Test
    void 스냅샷_유무와_무관하게_같은_결과() throws Exception {
        octoberData();
        long milk = createItem(mvc, owner.token(), "MILK", "우유");
        ledger(milk, branch, "RECEIPT", null, "2", kst(2026, 10, 15));
        JsonNode before = report("2026-10");

        closeService.close(owner.storeId(), YearMonth.of(2026, 9));
        JsonNode after = report("2026-10");
        assertThat(after).isEqualTo(before);
        assertQty(row(after, milk, branch), "opening", "0");
        assertQty(row(after, milk, branch), "closing", "2");
    }

    @Test
    void 이번달_조회_가능_미래달_400_형식오류_400() throws Exception {
        YearMonth now = YearMonth.now(PurchaseOrderService.KST);
        report(now.toString());
        String base = "/api/reports/monthly-stock";
        assertThat(getJson(mvc, owner.token(), base + "?month=" + now.plusMonths(1), 400).get("code").asText())
                .isEqualTo("INVALID_INPUT");
        getJson(mvc, owner.token(), base + "?month=2026-13", 400);
        getJson(mvc, owner.token(), base + "?month=202610", 400);
        getJson(mvc, owner.token(), base + "?month=", 400);
        getJson(mvc, owner.token(), base, 400);
    }

    @Test
    void 모두_0인_행은_빠진다() throws Exception {
        ledger(bean, main, "RECEIPT", null, "5", kst(2026, 9, 1));
        ledger(bean, main, "ISSUE", "SALE", "-5", kst(2026, 9, 2));
        assertThat(report("2026-10")).isEmpty();
        assertThat(report("2026-09")).hasSize(1);
    }

    @Test
    void 창고_필터와_다른_매장_창고_404() throws Exception {
        ledger(bean, main, "RECEIPT", null, "5", kst(2026, 10, 1));
        ledger(bean, branch, "RECEIPT", null, "2", kst(2026, 10, 1));
        JsonNode only = getJson(mvc, owner.token(), "/api/reports/monthly-stock?month=2026-10&warehouseId=" + branch, 200);
        assertThat(only).hasSize(1);
        assertThat(only.get(0).get("warehouseId").asLong()).isEqualTo(branch);
        Owner other = signup(mvc);
        long otherWh = createWarehouse(mvc, other.token(), "남의 창고");
        getJson(mvc, owner.token(), "/api/reports/monthly-stock?month=2026-10&warehouseId=" + otherWh, 404);
    }

    @Test
    void STAFF는_403_MANAGER는_200() throws Exception {
        String staff = createMember(mvc, owner.token(), "STAFF");
        getJson(mvc, staff, "/api/reports/monthly-stock?month=2026-10", 403);
        String manager = createMember(mvc, owner.token(), "MANAGER");
        getJson(mvc, manager, "/api/reports/monthly-stock?month=2026-10", 200);
    }

    @Test
    void 다른_매장_원장은_보이지_않는다() throws Exception {
        Owner other = signup(mvc);
        long otherWh = createWarehouse(mvc, other.token(), "남의 창고");
        long otherItem = createItem(mvc, other.token(), "X", "남의 품목");
        insertLedger(jdbc, other.storeId(), other.memberId(), otherItem, otherWh, "RECEIPT", null, "9",
                kst(2026, 10, 5));
        assertThat(report("2026-10")).isEmpty();
    }

    @Test
    void 정렬은_창고명_sku() throws Exception {
        long apple = createItem(mvc, owner.token(), "APPLE", "사과");
        ledger(bean, main, "RECEIPT", null, "1", kst(2026, 10, 1));
        ledger(apple, main, "RECEIPT", null, "1", kst(2026, 10, 1));
        ledger(bean, branch, "RECEIPT", null, "1", kst(2026, 10, 1));
        JsonNode rows = report("2026-10");
        assertThat(rows).extracting(r -> r.get("warehouseName").asText() + "/" + r.get("sku").asText())
                .containsExactly("1호점/BEAN", "본점/APPLE", "본점/BEAN");
    }

    @Test
    void CSV_내려받기_헤더() throws Exception {
        octoberData();
        var res = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/reports/monthly-stock.csv?month=2026-10")
                        .header("Authorization", "Bearer " + owner.token()))
                .andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getContentType()).isEqualTo("text/csv;charset=UTF-8");
        assertThat(res.getHeader("Content-Disposition"))
                .contains("filename*=UTF-8''%EC%88%98%EB%B6%88%EB%B6%80_2026-10.csv");
        byte[] body = res.getContentAsByteArray();
        String[] lines = new String(body, 3, body.length - 3, java.nio.charset.StandardCharsets.UTF_8).split("\r\n");
        assertThat(lines[1]).isEqualTo("본점,BEAN,원두,kg,10,5,1,0,2,1,0.5,3,-0.5,9,0");
    }
}
