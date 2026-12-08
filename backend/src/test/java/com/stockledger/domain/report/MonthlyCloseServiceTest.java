package com.stockledger.domain.report;

import static com.stockledger.domain.report.ReportFixtures.insertLedger;
import static com.stockledger.domain.report.ReportFixtures.kst;
import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class MonthlyCloseServiceTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired MonthlyCloseService closeService;

    Owner owner;
    long wh;
    long bean;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        wh = createWarehouse(mvc, owner.token(), "본점");
        bean = createItem(mvc, owner.token(), "BEAN", "원두");
    }

    private void ledger(String type, String qty, java.time.Instant at) {
        insertLedger(jdbc, owner.storeId(), owner.memberId(), bean, wh, type, null, qty, at);
    }

    private List<Map<String, Object>> snapshots() {
        return jdbc.queryForList("select * from monthly_stock_snapshot where store_id = ?", owner.storeId());
    }

    @Test
    void 마감하면_경계_이전_원장합이_closing() {
        ledger("RECEIPT", "10", kst(2026, 10, 5));
        ledger("ISSUE", "-3", kst(2026, 10, 20));
        ledger("ISSUE", "-1", kst(2026, 11, 1, 0, 0));
        assertThat(closeService.close(owner.storeId(), YearMonth.of(2026, 10))).isEqualTo(1);
        List<Map<String, Object>> rows = snapshots();
        assertThat(rows).hasSize(1);
        assertThat((BigDecimal) rows.get(0).get("closing_qty")).isEqualByComparingTo("7");
        assertThat(((java.sql.Date) rows.get(0).get("month")).toLocalDate()).isEqualTo(LocalDate.of(2026, 10, 1));
    }

    @Test
    void 다시_마감해도_그대로() {
        ledger("RECEIPT", "10", kst(2026, 10, 5));
        closeService.close(owner.storeId(), YearMonth.of(2026, 10));
        ledger("ISSUE", "-2", kst(2026, 10, 6)); // 끝난 달에 생길 수 없지만, 재실행이 덮어쓰지 않음을 확인
        assertThat(closeService.close(owner.storeId(), YearMonth.of(2026, 10))).isZero();
        assertThat((BigDecimal) snapshots().get(0).get("closing_qty")).isEqualByComparingTo("10");
    }

    @Test
    void 원장합_0이어도_행이_생긴다() {
        ledger("RECEIPT", "5", kst(2026, 10, 5));
        ledger("ISSUE", "-5", kst(2026, 10, 6));
        closeService.close(owner.storeId(), YearMonth.of(2026, 10));
        assertThat(snapshots()).hasSize(1);
        assertThat((BigDecimal) snapshots().get(0).get("closing_qty")).isEqualByComparingTo("0");
    }

    @Test
    void 다른_매장_원장은_섞이지_않는다() throws Exception {
        Owner other = signup(mvc);
        long otherWh = createWarehouse(mvc, other.token(), "남의 창고");
        long otherItem = createItem(mvc, other.token(), "X", "남의 품목");
        insertLedger(jdbc, other.storeId(), other.memberId(), otherItem, otherWh, "RECEIPT", null, "9",
                kst(2026, 10, 5));
        ledger("RECEIPT", "1", kst(2026, 10, 5));
        assertThat(closeService.close(owner.storeId(), YearMonth.of(2026, 10))).isEqualTo(1);
        assertThat(snapshots()).extracting(r -> ((Number) r.get("item_id")).longValue()).containsExactly(bean);
    }

    @Test
    void 끝나지_않은_달은_마감하지_않는다() {
        ledger("RECEIPT", "1", kst(2026, 10, 5));
        YearMonth now = YearMonth.now(com.stockledger.domain.purchase.PurchaseOrderService.KST);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> closeService.close(owner.storeId(), now))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> closeService.close(owner.storeId(), now.plusMonths(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(snapshots()).isEmpty();
    }
}
