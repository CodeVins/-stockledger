package com.stockledger.domain.stock;

import static com.stockledger.domain.stock.LotTestSupport.TODAY;
import static com.stockledger.domain.stock.LotTestSupport.body;
import static com.stockledger.domain.stock.LotTestSupport.createLotItem;
import static com.stockledger.domain.stock.LotTestSupport.lotQty;
import static com.stockledger.domain.stock.LotTestSupport.lotSum;
import static com.stockledger.domain.stock.LotTestSupport.onHand;
import static com.stockledger.domain.stock.LotTestSupport.returnIn;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.postWithKey;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.stockledger.support.TestFixtures.Owner;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** 락 전략마다 같은 동시 출고 시나리오: 로트 이중 차감 없음, 로트 합계 = 잔액, 빠른 로트부터 소진. */
abstract class StockLotConcurrencyTestBase {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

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
        Callable<Integer> worker = () -> {
            start.await();
            for (int i = 0; i < 25; i++) {
                postWithKey(mvc, owner.token(), "/api/issues", body(x, wh, 1, "purpose", "SALE"), newKey(), 201);
            }
            return 25;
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

        assertThat(done).isEqualTo(100);
        assertThat(onHand(jdbc, x, wh)).isEqualByComparingTo("200");
        assertThat(lotSum(jdbc, x, wh)).isEqualByComparingTo("200");
        assertThat(lotQty(jdbc, x, wh, TODAY.plusDays(3))).isEqualByComparingTo("0");
        assertThat(jdbc.queryForObject("SELECT COALESCE(SUM(qty), 0) FROM stock_ledger WHERE item_id = ?",
                java.math.BigDecimal.class, x)).isEqualByComparingTo("200");
    }
}
