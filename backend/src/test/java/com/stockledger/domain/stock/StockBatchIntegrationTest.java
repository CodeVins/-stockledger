package com.stockledger.domain.stock;

import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createMember;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.openStock;
import static com.stockledger.support.TestFixtures.patchJson;
import static com.stockledger.support.TestFixtures.postWithKey;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class StockBatchIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    Owner owner;
    long a;
    long b;
    long c;
    long warehouseId;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        a = createItem(mvc, owner.token(), "A-1", "원두");
        b = createItem(mvc, owner.token(), "B-1", "우유");
        c = createItem(mvc, owner.token(), "C-1", "시럽");
        warehouseId = createWarehouse(mvc, owner.token(), "1호점");
        openStock(mvc, owner.token(), a, warehouseId, "10");
        openStock(mvc, owner.token(), b, warehouseId, "5");
    }

    private static Map<String, Object> line(long itemId, Object qty) {
        return Map.of("itemId", itemId, "qty", qty);
    }

    private Map<String, Object> batch(List<Map<String, Object>> lines, Object... extra) {
        Map<String, Object> m = new HashMap<>(Map.of("warehouseId", warehouseId, "lines", lines));
        for (int i = 0; i < extra.length; i += 2) {
            m.put((String) extra[i], extra[i + 1]);
        }
        return m;
    }

    private JsonNode post(String token, String url, Map<String, Object> body, int status) throws Exception {
        return postWithKey(mvc, token, url, body, newKey(), status);
    }

    private BigDecimal onHand(long itemId) {
        return jdbc.queryForObject("select on_hand from stock_balance where item_id = ? and warehouse_id = ?",
                BigDecimal.class, itemId, warehouseId);
    }

    private int ledgerRows(String type) {
        return jdbc.queryForObject("select count(*) from stock_ledger where store_id = ? and type = ?",
                Integer.class, owner.storeId(), type);
    }

    @Test
    void 여러_품목_출고_원장과_응답_순서() throws Exception {
        JsonNode res = post(owner.token(), "/api/issues/batch",
                batch(List.of(line(b, 2), line(a, 3)), "purpose", "SALE"), 201);

        JsonNode lines = res.get("lines");
        assertThat(lines).hasSize(2);
        assertThat(lines.get(0).get("itemId").asLong()).isEqualTo(b);
        assertThat(lines.get(0).get("available").decimalValue()).isEqualByComparingTo("3");
        assertThat(lines.get(1).get("itemId").asLong()).isEqualTo(a);
        assertThat(lines.get(1).get("available").decimalValue()).isEqualByComparingTo("7");
        assertThat(ledgerRows("ISSUE")).isEqualTo(2);
        assertThat(jdbc.queryForList("select distinct reason from stock_ledger where store_id = ? and type = 'ISSUE'",
                String.class, owner.storeId())).containsExactly("SALE");
    }

    @Test
    void 한_줄이라도_부족하면_전부_롤백() throws Exception {
        JsonNode res = post(owner.token(), "/api/issues/batch",
                batch(List.of(line(a, 3), line(c, 1)), "purpose", "SALE"), 409);

        assertThat(res.get("code").asText()).isEqualTo("INSUFFICIENT_STOCK");
        assertThat(res.get("message").asText()).contains("시럽");
        assertThat(onHand(a)).isEqualByComparingTo("10");
        assertThat(ledgerRows("ISSUE")).isZero();
    }

    @Test
    void 같은_키_재시도는_한_번만_처리() throws Exception {
        String key = newKey();
        Map<String, Object> body = batch(List.of(line(a, 3)), "purpose", "SALE");
        JsonNode first = postWithKey(mvc, owner.token(), "/api/issues/batch", body, key, 201);
        JsonNode second = postWithKey(mvc, owner.token(), "/api/issues/batch", body, key, 201);

        assertThat(second.get("lines").get(0).get("ledgerId").asLong())
                .isEqualTo(first.get("lines").get(0).get("ledgerId").asLong());
        assertThat(onHand(a)).isEqualByComparingTo("7");
    }

    @Test
    void 폐기_일괄과_기타는_메모_필수() throws Exception {
        post(owner.token(), "/api/disposals/batch", batch(List.of(line(a, 1)), "reason", "OTHER"), 400);
        JsonNode ok = post(owner.token(), "/api/disposals/batch",
                batch(List.of(line(a, 1), line(b, 1)), "reason", "EXPIRED"), 201);
        assertThat(ok.get("lines").get(0).get("type").asText()).isEqualTo("DISPOSAL");
        assertThat(onHand(a)).isEqualByComparingTo("9");
        assertThat(onHand(b)).isEqualByComparingTo("4");
    }

    @Test
    void 고객_반품_일괄과_메모_필수() throws Exception {
        post(owner.token(), "/api/returns/batch", batch(List.of(line(a, 1))), 400);
        JsonNode ok = post(owner.token(), "/api/returns/batch",
                batch(List.of(line(a, 1), line(c, 2)), "memo", "미개봉"), 201);
        assertThat(ok.get("lines").get(1).get("type").asText()).isEqualTo("RETURN_IN");
        assertThat(ok.get("lines").get(1).get("onHand").decimalValue()).isEqualByComparingTo("2");
        assertThat(onHand(a)).isEqualByComparingTo("11");
    }

    @Test
    void 같은_품목_중복이면_400() throws Exception {
        JsonNode res = post(owner.token(), "/api/issues/batch",
                batch(List.of(line(a, 1), line(a, 2)), "purpose", "SALE"), 400);
        assertThat(res.get("code").asText()).isEqualTo("INVALID_INPUT");
        assertThat(ledgerRows("ISSUE")).isZero();
    }

    @Test
    void 줄이_0개거나_101개면_400() throws Exception {
        post(owner.token(), "/api/issues/batch", batch(List.of(), "purpose", "SALE"), 400);
        List<Map<String, Object>> many = new ArrayList<>();
        for (int i = 0; i < 101; i++) {
            many.add(line(1_000_000L + i, 1));
        }
        post(owner.token(), "/api/issues/batch", batch(many, "purpose", "SALE"), 400);
    }

    @Test
    void 다른_매장_품목이면_404() throws Exception {
        Owner other = signup(mvc);
        long foreign = createItem(mvc, other.token(), "X-1", "남의 품목");
        JsonNode res = post(owner.token(), "/api/issues/batch",
                batch(List.of(line(a, 1), line(foreign, 1)), "purpose", "SALE"), 404);
        assertThat(res.get("code").asText()).isEqualTo("ITEM_NOT_FOUND");
    }

    @Test
    void 비활성_품목이면_409() throws Exception {
        patchJson(mvc, owner.token(), "/api/items/" + b, Map.of("active", false), 200);
        JsonNode res = post(owner.token(), "/api/issues/batch",
                batch(List.of(line(a, 1), line(b, 1)), "purpose", "SALE"), 409);
        assertThat(res.get("code").asText()).isEqualTo("INACTIVE_TARGET");
    }

    @Test
    void STAFF도_일괄_출고_가능() throws Exception {
        String staff = createMember(mvc, owner.token(), "STAFF");
        post(staff, "/api/issues/batch", batch(List.of(line(a, 1)), "purpose", "USAGE"), 201);
    }

    @Test
    void 단건_출고_부족_메시지는_그대로() throws Exception {
        JsonNode res = post(owner.token(), "/api/issues",
                Map.of("itemId", c, "warehouseId", warehouseId, "qty", 1, "purpose", "SALE"), 409);
        assertThat(res.get("message").asText()).isEqualTo("가용 재고가 부족합니다.");
    }

    @Test
    void 반대_순서_동시_처리도_교착_없음() throws Exception {
        long x = createItem(mvc, owner.token(), "X-2", "컵");
        long y = createItem(mvc, owner.token(), "Y-2", "뚜껑");
        openStock(mvc, owner.token(), x, warehouseId, "1000");
        openStock(mvc, owner.token(), y, warehouseId, "1000");
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Integer> forward = worker(start, List.of(line(x, 1), line(y, 1)));
        Callable<Integer> backward = worker(start, List.of(line(y, 1), line(x, 1)));
        List<Future<Integer>> futures = List.of(pool.submit(forward), pool.submit(backward));
        start.countDown();
        int ok = 0;
        for (Future<Integer> f : futures) {
            ok += f.get();
        }
        pool.shutdown();

        assertThat(ok).isEqualTo(40);
        assertThat(onHand(x)).isEqualByComparingTo("960");
        assertThat(onHand(y)).isEqualByComparingTo("960");
    }

    private Callable<Integer> worker(CountDownLatch start, List<Map<String, Object>> lines) {
        return () -> {
            start.await();
            int ok = 0;
            for (int i = 0; i < 20; i++) {
                post(owner.token(), "/api/issues/batch", batch(lines, "purpose", "SALE"), 201);
                ok++;
            }
            return ok;
        };
    }
}
