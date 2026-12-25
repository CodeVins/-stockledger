package com.stockledger.domain.stock;

import static com.stockledger.domain.stock.LotTestSupport.TODAY;
import static com.stockledger.domain.stock.LotTestSupport.body;
import static com.stockledger.domain.stock.LotTestSupport.createLotItem;
import static com.stockledger.domain.stock.LotTestSupport.lotQty;
import static com.stockledger.domain.stock.LotTestSupport.lotSum;
import static com.stockledger.domain.stock.LotTestSupport.onHand;
import static com.stockledger.domain.stock.LotTestSupport.returnIn;
import static com.stockledger.support.TestFixtures.JSON;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.stockledger.domain.stock.strategy.LockStrategyType;
import com.stockledger.support.TestFixtures.Owner;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** 세 락 전략 공용: 동시 출고 뒤에도 로트 합계 = 잔액 = 원장 합계. 낙관적 락만 재시도 소진(STOCK_CONFLICT) 실패를 허용한다. */
abstract class StockLotConcurrencyTestBase {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired StockService stockService;

    @Test
    void 동시_출고_로트_합계_유지() throws Exception {
        Owner owner = signup(mvc);
        long x = createLotItem(mvc, owner.token(), "MILK", "우유");
        long wh = createWarehouse(mvc, owner.token(), "1호점");
        returnIn(mvc, owner.token(), x, wh, 100, TODAY.plusDays(3));
        returnIn(mvc, owner.token(), x, wh, 100, TODAY.plusDays(6));
        returnIn(mvc, owner.token(), x, wh, 100, TODAY.plusDays(9));

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        ConcurrentLinkedQueue<String> failures = new ConcurrentLinkedQueue<>();
        Callable<Integer> worker = () -> {
            start.await();
            int ok = 0;
            for (int i = 0; i < 25; i++) {
                MvcResult r = mvc.perform(post("/api/issues").header("Authorization", "Bearer " + owner.token())
                        .header("Idempotency-Key", newKey()).contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(body(x, wh, 1, "purpose", "SALE")))).andReturn();
                if (r.getResponse().getStatus() == 201) {
                    ok++;
                } else {
                    failures.add(JSON.readTree(r.getResponse().getContentAsString()).path("code").asText());
                }
            }
            return ok;
        };
        List<Future<Integer>> futures = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            futures.add(pool.submit(worker));
        }
        start.countDown();
        int done = 0;
        for (Future<Integer> f : futures) {
            done += f.get();
        }
        pool.shutdown();

        if (stockService.strategyType() == LockStrategyType.OPTIMISTIC) {
            assertThat(failures).isSubsetOf("STOCK_CONFLICT");
        } else {
            assertThat(failures).isEmpty();
        }
        BigDecimal left = BigDecimal.valueOf(300 - done);
        assertThat(onHand(jdbc, x, wh)).isEqualByComparingTo(left);
        assertThat(lotSum(jdbc, x, wh)).isEqualByComparingTo(left);
        if (done == 100) {
            assertThat(lotQty(jdbc, x, wh, TODAY.plusDays(3))).isEqualByComparingTo("0");
        }
        assertThat(jdbc.queryForObject("SELECT COALESCE(SUM(qty), 0) FROM stock_ledger WHERE item_id = ?",
                BigDecimal.class, x)).isEqualByComparingTo(left);
    }

    /** 이동 요청이 잡아 둔 만큼은 지나지 않은 로트에 남아 있어야 출발할 수 있다. */
    @Test
    void 동시_이동_요청과_출고_잡아_둔_재고_유지() throws Exception {
        Owner owner = signup(mvc);
        long x = createLotItem(mvc, owner.token(), "MILK", "우유");
        long wh = createWarehouse(mvc, owner.token(), "1호점");
        long other = createWarehouse(mvc, owner.token(), "2호점");
        returnIn(mvc, owner.token(), x, wh, 100, TODAY.minusDays(1));
        returnIn(mvc, owner.token(), x, wh, 100, TODAY.plusDays(5));
        Map<String, Object> issue = body(x, wh, 1, "purpose", "SALE");
        Map<String, Object> transfer = Map.of("fromWarehouseId", wh, "toWarehouseId", other,
                "lines", List.of(Map.of("itemId", x, "qty", 1)));

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        ConcurrentLinkedQueue<String> failures = new ConcurrentLinkedQueue<>();
        List<Future<?>> futures = new ArrayList<>();
        for (int t = 0; t < 4; t++) {
            int offset = t;
            futures.add(pool.submit(() -> {
                start.await();
                for (int i = 0; i < 40; i++) {
                    boolean isIssue = (i + offset) % 2 == 0;
                    MvcResult r = mvc.perform(post(isIssue ? "/api/issues" : "/api/transfers")
                            .header("Authorization", "Bearer " + owner.token()).header("Idempotency-Key", newKey())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(JSON.writeValueAsString(isIssue ? issue : transfer))).andReturn();
                    if (r.getResponse().getStatus() != 201) {
                        failures.add(JSON.readTree(r.getResponse().getContentAsString()).path("code").asText());
                    }
                }
                return null;
            }));
        }
        start.countDown();
        for (Future<?> f : futures) {
            f.get();
        }
        pool.shutdown();

        if (stockService.strategyType() == LockStrategyType.OPTIMISTIC) {
            assertThat(failures).isSubsetOf("EXPIRED_STOCK_ONLY", "STOCK_CONFLICT");
        } else {
            assertThat(failures).hasSize(60).containsOnly("EXPIRED_STOCK_ONLY");
        }
        BigDecimal allocated = jdbc.queryForObject(
                "SELECT allocated FROM stock_balance WHERE item_id = ? AND warehouse_id = ?", BigDecimal.class, x, wh);
        assertThat(allocated).isPositive();
        assertThat(lotQty(jdbc, x, wh, TODAY.plusDays(5))).isGreaterThanOrEqualTo(allocated);
        assertThat(lotSum(jdbc, x, wh)).isEqualByComparingTo(onHand(jdbc, x, wh));
    }
}
