package com.stockledger.domain.report;

import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.stockledger.domain.report.dto.MonthlyStockRow;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.assertj.core.api.recursive.comparison.RecursiveComparisonConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 월별 수불부 성능 비교(실행: BENCH=1 ./gradlew test --tests '*MonthlyReportBenchmarkTest').
 * 대상 매장: 품목 200 × 창고 3, 원장 50만 건(2025-12 ~ 2026-11). 다른 매장 몫 450만 건(대상은 테이블의 10%). 2026-11 수불부를
 * (a) 원장 합계로 기초 계산 (b) 2026-10 스냅샷으로 기초 계산, 각각 인덱스 (store_id, occurred_at) 없이/있이 잰다.
 * 결과는 [BENCH] 줄 → docs/benchmarks/2026-12-monthly-report.md.
 */
@IntegrationTest
@EnabledIfEnvironmentVariable(named = "BENCH", matches = "1")
class MonthlyReportBenchmarkTest {

    private static final int ITEMS = 200;
    private static final int LEDGER_ROWS = 500_000;
    private static final int OTHER_STORES_ROWS = 4_500_000;
    private static final YearMonth TARGET = YearMonth.of(2026, 11);
    private static final RecursiveComparisonConfiguration BY_VALUE = RecursiveComparisonConfiguration.builder()
            .withComparatorForType(BigDecimal::compareTo, BigDecimal.class).build();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired MonthlyStockReportService reportService;
    @Autowired MonthlyCloseService closeService;

    @Test
    void 스냅샷과_인덱스_전후_비교() throws Exception {
        Owner owner = seedStore(LEDGER_ROWS);
        seedStore(OTHER_STORES_ROWS); // 다른 매장들 몫: 대상 매장이 테이블의 10%가 되게
        jdbc.execute("ANALYZE stock_ledger");
        long store = owner.storeId();

        List<MonthlyStockRow> live = measure("noIndex ledgerOpening", store);
        closeService.close(store, TARGET.minusMonths(1));
        List<MonthlyStockRow> snap = measure("noIndex snapshotOpening", store);
        assertThat(snap).usingRecursiveFieldByFieldElementComparator(BY_VALUE).isEqualTo(live);
        explain("noIndex", store);

        try {
            jdbc.execute("CREATE INDEX idx_ledger_store_time ON stock_ledger (store_id, occurred_at)");
            jdbc.execute("ANALYZE stock_ledger");
            jdbc.update("DELETE FROM monthly_stock_snapshot WHERE store_id = ?", store);
            measure("index ledgerOpening", store);
            closeService.close(store, TARGET.minusMonths(1));
            measure("index snapshotOpening", store);
            explain("index", store);
        } finally {
            jdbc.execute("DROP INDEX IF EXISTS idx_ledger_store_time");
        }
    }

    private Owner seedStore(int ledgerRows) throws Exception {
        Owner owner = signup(mvc);
        List<Long> whs = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            whs.add(createWarehouse(mvc, owner.token(), "창고" + i));
        }
        List<Long> items = jdbc.queryForList("""
                INSERT INTO item(store_id, sku, name, unit, created_at, updated_at)
                SELECT ?, 'SKU' || g, '품목' || g, 'ea', now(), now() FROM generate_series(1, ?) g RETURNING id
                """, Long.class, owner.storeId(), ITEMS);
        jdbc.update("""
                INSERT INTO stock_ledger(store_id, item_id, warehouse_id, type, qty, occurred_at, created_by)
                SELECT ?, (?::bigint[])[1 + g % ?], (?::bigint[])[1 + (g / ?) % 3],
                       CASE WHEN g % 3 = 0 THEN 'ISSUE' ELSE 'RECEIPT' END,
                       CASE WHEN g % 3 = 0 THEN -1 ELSE 2 END,
                       timestamptz '2025-12-01 00:00+09' + (g::float8 / ?) * interval '365 days', ?
                FROM generate_series(0, ? - 1) g
                """, owner.storeId(), array(items), ITEMS, array(whs), ITEMS, ledgerRows, owner.memberId(),
                ledgerRows);
        return owner;
    }

    private static String array(List<Long> ids) {
        return ids.stream().map(String::valueOf).collect(Collectors.joining(",", "{", "}"));
    }

    private List<MonthlyStockRow> measure(String scenario, long store) {
        List<MonthlyStockRow> result = null;
        for (int i = 0; i < 3; i++) {
            result = reportService.report(store, TARGET, null);
        }
        long[] ms = new long[10];
        for (int i = 0; i < ms.length; i++) {
            long t = System.nanoTime();
            result = reportService.report(store, TARGET, null);
            ms[i] = (System.nanoTime() - t) / 1_000_000;
        }
        Arrays.sort(ms);
        System.out.printf("[BENCH] %s rows=%d medianMs=%d minMs=%d maxMs=%d%n", scenario, result.size(),
                (ms[4] + ms[5]) / 2, ms[0], ms[9]);
        return result;
    }

    private void explain(String label, long store) {
        String start = "timestamptz '2026-11-01 00:00+09'";
        String end = "timestamptz '2026-12-01 00:00+09'";
        print(label + " ledgerOpening", "SELECT item_id, warehouse_id, SUM(qty) FROM stock_ledger WHERE store_id = "
                + store + " AND occurred_at < " + start + " GROUP BY item_id, warehouse_id");
        print(label + " monthSums", "SELECT item_id, warehouse_id, type, SUM(qty) FROM stock_ledger WHERE store_id = "
                + store + " AND occurred_at >= " + start + " AND occurred_at < " + end
                + " GROUP BY item_id, warehouse_id, type");
    }

    private void print(String label, String sql) {
        List<String> plan = jdbc.queryForList("EXPLAIN (ANALYZE, BUFFERS) " + sql, String.class);
        System.out.println("[BENCH-PLAN] " + label);
        plan.forEach(line -> System.out.println("[BENCH-PLAN]   " + line));
    }
}
