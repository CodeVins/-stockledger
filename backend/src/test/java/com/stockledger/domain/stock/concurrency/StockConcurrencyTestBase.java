package com.stockledger.domain.stock.concurrency;

import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.stockledger.domain.member.Role;
import com.stockledger.domain.stock.BalanceDelta;
import com.stockledger.domain.stock.StockCommandExecutor;
import com.stockledger.domain.stock.StockChange;
import com.stockledger.domain.stock.StockMovementService;
import com.stockledger.domain.stock.StockService;
import com.stockledger.domain.stock.dto.IssuePurpose;
import com.stockledger.domain.stock.dto.IssueRequest;
import com.stockledger.domain.stock.dto.MovementResponse;
import com.stockledger.domain.stock.dto.OpeningRequest;
import com.stockledger.domain.stock.dto.ReturnRequest;
import com.stockledger.domain.stock.strategy.LockStrategyType;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import com.stockledger.global.security.LoginMember;
import com.stockledger.support.TestFixtures.Owner;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 같은 품목·창고에 요청을 동시에 몰아넣고 재고 정합성을 검증한다. 하위 클래스가 락 전략을 지정.
 * 결과(성공/실패/소요 시간/재시도)는 [BENCH] 줄로 출력 → docs/benchmarks/에 정리.
 */
abstract class StockConcurrencyTestBase {

    static final int THREADS = 32;

    @Autowired MockMvc mvc;
    @Autowired StockMovementService movementService;
    @Autowired StockCommandExecutor executor;
    @Autowired StockService stockService;
    @Autowired JdbcTemplate jdbc;

    LoginMember me;
    long itemId;
    long warehouseId;

    @BeforeEach
    void setUp() throws Exception {
        Owner owner = signup(mvc);
        itemId = createItem(mvc, owner.token(), "HOT-1", "인기 품목");
        warehouseId = createWarehouse(mvc, owner.token(), "1호점");
        me = new LoginMember(owner.memberId(), owner.storeId(), Role.OWNER);
    }

    /** 결과 집계: 성공 수, 에러 코드별 수, 그 외 예외. */
    record Outcome(int success, Map<String, Integer> failures, long elapsedMs, long retries) {
        int failed(ErrorCode code) {
            return failures.getOrDefault(code.name(), 0);
        }

        int unexpected() {
            return failures.entrySet().stream().filter(e -> e.getKey().startsWith("UNEXPECTED"))
                    .mapToInt(Map.Entry::getValue).sum();
        }
    }

    Outcome runConcurrently(List<Callable<MovementResponse>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MovementResponse>> futures = new ArrayList<>();
        for (Callable<MovementResponse> task : tasks) {
            futures.add(pool.submit(() -> {
                start.await();
                return task.call();
            }));
        }
        long retriesBefore = executor.retryCount();
        long t0 = System.nanoTime();
        start.countDown();

        int success = 0;
        Map<String, Integer> failures = new ConcurrentHashMap<>();
        for (Future<MovementResponse> f : futures) {
            try {
                f.get(60, TimeUnit.SECONDS);
                success++;
            } catch (java.util.concurrent.ExecutionException e) {
                String key = e.getCause() instanceof BusinessException be
                        ? be.getErrorCode().name()
                        : "UNEXPECTED:" + e.getCause().getClass().getSimpleName();
                failures.merge(key, 1, Integer::sum);
            }
        }
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000;
        pool.shutdown();
        return new Outcome(success, failures, elapsedMs, executor.retryCount() - retriesBefore);
    }

    void open(String qty) {
        movementService.opening(me, newKey(), new OpeningRequest(itemId, warehouseId, new BigDecimal(qty), null, null));
    }

    Callable<MovementResponse> issueOne(String key) {
        return () -> movementService.issue(me, key,
                new IssueRequest(itemId, warehouseId, BigDecimal.ONE, IssuePurpose.SALE, null, null));
    }

    Callable<MovementResponse> returnOne() {
        return () -> movementService.returnIn(me, newKey(),
                new ReturnRequest(itemId, warehouseId, BigDecimal.ONE, "반품", null));
    }

    BigDecimal onHand() {
        return jdbc.queryForObject("select on_hand from stock_balance where item_id = ? and warehouse_id = ?",
                BigDecimal.class, itemId, warehouseId);
    }

    BigDecimal ledgerSum() {
        return jdbc.queryForObject("select coalesce(sum(qty), 0) from stock_ledger where item_id = ?",
                BigDecimal.class, itemId);
    }

    int ledgerRows(String type) {
        return jdbc.queryForObject("select count(*) from stock_ledger where item_id = ? and type = ?",
                Integer.class, itemId, type);
    }

    void bench(String scenario, Outcome o) {
        System.out.printf("[BENCH] %s %s success=%d failures=%s onHand=%s elapsedMs=%d retries=%d%n",
                stockService.strategyType(), scenario, o.success(), o.failures(), onHand().toPlainString(),
                o.elapsedMs(), o.retries());
    }

    @Test
    void 동시_출고_100건_재고_50() throws Exception {
        open("50");
        List<Callable<MovementResponse>> tasks = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            tasks.add(issueOne(newKey()));
        }
        Outcome o = runConcurrently(tasks);
        bench("issue100-stock50", o);

        assertThat(o.unexpected()).as("예상 못한 예외: %s", o.failures()).isZero();
        assertThat(o.success()).isEqualTo(50);
        assertThat(o.failed(ErrorCode.INSUFFICIENT_STOCK)).isEqualTo(50);
        assertThat(onHand()).isEqualByComparingTo("0");
        assertThat(ledgerRows("ISSUE")).isEqualTo(50);
        assertThat(ledgerSum()).isEqualByComparingTo(onHand());
    }

    @Test
    void 출고_60과_반품_40_동시() throws Exception {
        open("100");
        List<Callable<MovementResponse>> tasks = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            tasks.add(i % 5 < 3 ? issueOne(newKey()) : returnOne());
        }
        Outcome o = runConcurrently(tasks);
        bench("issue60-return40", o);

        // 정합성은 모든 방식에서 필수. 낙관적 락만 경합이 심하면 재시도 소진(STOCK_CONFLICT)이 허용된 실패다.
        if (stockService.strategyType() == LockStrategyType.OPTIMISTIC) {
            assertThat(o.failures().keySet()).as("실패: %s", o.failures())
                    .isSubsetOf(ErrorCode.STOCK_CONFLICT.name());
        } else {
            assertThat(o.failures()).as("실패: %s", o.failures()).isEmpty();
            assertThat(onHand()).isEqualByComparingTo("80");
        }
        BigDecimal expected = new BigDecimal(100 - ledgerRows("ISSUE") + ledgerRows("RETURN_IN"));
        assertThat(onHand()).isEqualByComparingTo(expected);
        assertThat(ledgerSum()).isEqualByComparingTo(onHand());
        assertThat(o.success()).isEqualTo(ledgerRows("ISSUE") + ledgerRows("RETURN_IN"));
    }

    @Test
    void 같은_키_10건_동시() throws Exception {
        open("10");
        String key = newKey();
        List<Callable<MovementResponse>> tasks = new ArrayList<>();
        List<MovementResponse> responses = java.util.Collections.synchronizedList(new ArrayList<>());
        for (int i = 0; i < 10; i++) {
            Callable<MovementResponse> issue = issueOne(key);
            tasks.add(() -> {
                MovementResponse r = issue.call();
                responses.add(r);
                return r;
            });
        }
        Outcome o = runConcurrently(tasks);
        bench("same-key-x10", o);

        assertThat(o.failures()).as("실패: %s", o.failures()).isEmpty();
        assertThat(ledgerRows("ISSUE")).isEqualTo(1);
        assertThat(onHand()).isEqualByComparingTo("9");
        assertThat(responses.stream().map(MovementResponse::ledgerId).distinct()).hasSize(1);
    }

    Callable<MovementResponse> allocateOne() {
        return () -> {
            executor.execute(() -> stockService.apply(new StockChange(me.storeId(), itemId, warehouseId, null, null,
                    BalanceDelta.allocated(BigDecimal.ONE), null, me.memberId(), null, null, null)));
            return null;
        };
    }

    @Test
    void 할당_50건과_출고_50건_동시_재고_60에서_가용_음수_없음() throws Exception {
        open("60");
        List<Callable<MovementResponse>> tasks = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            tasks.add(i % 2 == 0 ? allocateOne() : issueOne(newKey()));
        }
        Outcome o = runConcurrently(tasks);
        bench("allocate50-issue50-stock60", o);

        assertThat(o.unexpected()).as("예상 못한 예외: %s", o.failures()).isZero();
        BigDecimal allocated = jdbc.queryForObject(
                "select allocated from stock_balance where item_id = ? and warehouse_id = ?", BigDecimal.class,
                itemId, warehouseId);
        assertThat(onHand().subtract(allocated).signum()).isGreaterThanOrEqualTo(0);
        int issued = ledgerRows("ISSUE");
        assertThat(onHand()).isEqualByComparingTo(new BigDecimal(60 - issued));
        assertThat(allocated.intValue() + issued).isEqualTo(o.success()).isLessThanOrEqualTo(60);
        assertThat(ledgerSum()).isEqualByComparingTo(onHand());
    }
}
