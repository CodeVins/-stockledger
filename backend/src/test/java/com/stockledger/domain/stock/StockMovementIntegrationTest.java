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
import com.stockledger.domain.member.Role;
import com.stockledger.domain.stock.dto.OpeningRequest;
import com.stockledger.global.security.LoginMember;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.math.BigDecimal;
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
class StockMovementIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired StockMovementService movementService;

    Owner owner;
    long itemId;
    long warehouseId;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        itemId = createItem(mvc, owner.token(), "BEAN-1", "원두");
        warehouseId = createWarehouse(mvc, owner.token(), "1호점");
    }

    private Map<String, Object> body(Object qty, Object... extra) {
        Map<String, Object> m = new HashMap<>(Map.of("itemId", itemId, "warehouseId", warehouseId, "qty", qty));
        for (int i = 0; i < extra.length; i += 2) {
            m.put((String) extra[i], extra[i + 1]);
        }
        return m;
    }

    private JsonNode post(String token, String url, Map<String, Object> body, int status) throws Exception {
        return postWithKey(mvc, token, url, body, newKey(), status);
    }

    private int ledgerRows() {
        return jdbc.queryForObject("select count(*) from stock_ledger where item_id = ?", Integer.class, itemId);
    }

    @Test
    void 초기재고_후_출고_반품_폐기_잔액과_응답() throws Exception {
        JsonNode opening = openStock(mvc, owner.token(), itemId, warehouseId, "10");
        assertThat(opening.get("type").asText()).isEqualTo("ADJUSTMENT");
        assertThat(opening.get("onHand").decimalValue()).isEqualByComparingTo("10");

        JsonNode issue = post(owner.token(), "/api/issues", body(3, "purpose", "SALE"), 201);
        assertThat(issue.get("type").asText()).isEqualTo("ISSUE");
        assertThat(issue.get("qty").decimalValue()).isEqualByComparingTo("-3");

        JsonNode ret = post(owner.token(), "/api/returns", body(1, "memo", "미개봉 반품"), 201);
        assertThat(ret.get("type").asText()).isEqualTo("RETURN_IN");
        assertThat(ret.get("qty").decimalValue()).isEqualByComparingTo("1");

        JsonNode disposal = post(owner.token(), "/api/disposals", body(2, "reason", "EXPIRED"), 201);
        assertThat(disposal.get("type").asText()).isEqualTo("DISPOSAL");
        assertThat(disposal.get("qty").decimalValue()).isEqualByComparingTo("-2");
        assertThat(disposal.get("onHand").decimalValue()).isEqualByComparingTo("6");
        assertThat(disposal.get("available").decimalValue()).isEqualByComparingTo("6");
        assertThat(disposal.get("ledgerId").asLong()).isPositive();

        String reason = jdbc.queryForObject("select reason from stock_ledger where id = ?", String.class,
                issue.get("ledgerId").asLong());
        assertThat(reason).isEqualTo("SALE");
    }

    @Test
    void 초기재고는_원장이_있으면_409() throws Exception {
        post(owner.token(), "/api/returns", body(1, "memo", "반품"), 201);
        JsonNode res = post(owner.token(), "/api/stocks/opening", body(5), 409);
        assertThat(res.get("code").asText()).isEqualTo("OPENING_NOT_ALLOWED");
    }

    @Test
    void 초기재고를_정정하면_다시_등록할_수_있다() throws Exception {
        long wrong = openStock(mvc, owner.token(), itemId, warehouseId, "100").get("ledgerId").asLong();
        postWithKey(mvc, owner.token(), "/api/ledger/" + wrong + "/reverse", Map.of("memo", "10을 100으로 입력"),
                newKey(), 201);

        JsonNode reopened = openStock(mvc, owner.token(), itemId, warehouseId, "10");
        assertThat(reopened.get("onHand").decimalValue()).isEqualByComparingTo("10");
    }

    @Test
    void 정정되지_않은_기록이_하나라도_있으면_초기재고_409() throws Exception {
        long wrong = openStock(mvc, owner.token(), itemId, warehouseId, "100").get("ledgerId").asLong();
        post(owner.token(), "/api/issues", body(1, "purpose", "SALE"), 201);
        postWithKey(mvc, owner.token(), "/api/ledger/" + wrong + "/reverse", Map.of(), newKey(), 409);
        post(owner.token(), "/api/returns", body(100, "memo", "보충"), 201);
        postWithKey(mvc, owner.token(), "/api/ledger/" + wrong + "/reverse", Map.of(), newKey(), 201);

        assertThat(post(owner.token(), "/api/stocks/opening", body(10), 409).get("code").asText())
                .isEqualTo("OPENING_NOT_ALLOWED");
    }

    @Test
    void 초기재고_동시_2건은_하나만_성공() throws Exception {
        LoginMember me = new LoginMember(owner.memberId(), owner.storeId(), Role.OWNER);
        OpeningRequest req = new OpeningRequest(itemId, warehouseId, new BigDecimal("5"), null, null);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Boolean> task = () -> {
            start.await();
            try {
                movementService.opening(me, newKey(), req);
                return true;
            } catch (RuntimeException e) {
                return false;
            }
        };
        List<Future<Boolean>> futures = List.of(pool.submit(task), pool.submit(task));
        start.countDown();
        int success = 0;
        for (Future<Boolean> f : futures) {
            success += f.get() ? 1 : 0;
        }
        pool.shutdown();

        assertThat(success).isEqualTo(1);
        assertThat(jdbc.queryForObject("select on_hand from stock_balance where item_id = ?", BigDecimal.class,
                itemId)).isEqualByComparingTo("5");
        assertThat(ledgerRows()).isEqualTo(1);
    }

    @Test
    void staff는_출고_가능_초기재고는_403() throws Exception {
        openStock(mvc, owner.token(), itemId, warehouseId, "5");
        String staff = createMember(mvc, owner.token(), "STAFF");
        post(staff, "/api/issues", body(1, "purpose", "USAGE"), 201);
        post(staff, "/api/disposals", body(1, "reason", "DAMAGED"), 201);
        post(staff, "/api/returns", body(1, "memo", "반품"), 201);

        Long otherWarehouse = createWarehouse(mvc, owner.token(), "2호점");
        postWithKey(mvc, staff, "/api/stocks/opening",
                Map.of("itemId", itemId, "warehouseId", otherWarehouse, "qty", 1), newKey(), 403);
    }

    @Test
    void 가용_초과_출고는_409_INSUFFICIENT_STOCK() throws Exception {
        openStock(mvc, owner.token(), itemId, warehouseId, "2");
        JsonNode res = post(owner.token(), "/api/issues", body(3, "purpose", "SALE"), 409);
        assertThat(res.get("code").asText()).isEqualTo("INSUFFICIENT_STOCK");
        assertThat(post(owner.token(), "/api/disposals", body("2.001", "reason", "EXPIRED"), 409)
                .get("code").asText()).isEqualTo("INSUFFICIENT_STOCK");
    }

    @Test
    void Idempotency_Key_없으면_400() throws Exception {
        JsonNode res = postWithKey(mvc, owner.token(), "/api/returns", body(1, "memo", "반품"), null, 400);
        assertThat(res.get("code").asText()).isEqualTo("IDEMPOTENCY_KEY_REQUIRED");
        assertThat(ledgerRows()).isZero();
    }

    @Test
    void 같은_키_재요청은_같은_응답_원장_1행() throws Exception {
        openStock(mvc, owner.token(), itemId, warehouseId, "5");
        String key = newKey();
        JsonNode first = postWithKey(mvc, owner.token(), "/api/issues", body(1, "purpose", "SALE"), key, 201);
        JsonNode second = postWithKey(mvc, owner.token(), "/api/issues", body(1, "purpose", "SALE"), key, 201);
        assertThat(second).isEqualTo(first);
        assertThat(ledgerRows()).isEqualTo(2);

        JsonNode reused = postWithKey(mvc, owner.token(), "/api/issues", body(2, "purpose", "SALE"), key, 422);
        assertThat(reused.get("code").asText()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
    }

    @Test
    void 다른_매장_품목이나_창고면_404() throws Exception {
        Owner other = signup(mvc);
        Long otherItem = createItem(mvc, other.token(), "X", "남의 품목");
        Long otherWarehouse = createWarehouse(mvc, other.token(), "남의 창고");

        assertThat(postWithKey(mvc, owner.token(), "/api/returns",
                Map.of("itemId", otherItem, "warehouseId", warehouseId, "qty", 1, "memo", "m"), newKey(), 404)
                .get("code").asText()).isEqualTo("ITEM_NOT_FOUND");
        assertThat(postWithKey(mvc, owner.token(), "/api/returns",
                Map.of("itemId", itemId, "warehouseId", otherWarehouse, "qty", 1, "memo", "m"), newKey(), 404)
                .get("code").asText()).isEqualTo("WAREHOUSE_NOT_FOUND");
    }

    @Test
    void 비활성_품목_출고는_409_INACTIVE_TARGET() throws Exception {
        openStock(mvc, owner.token(), itemId, warehouseId, "5");
        patchJson(mvc, owner.token(), "/api/items/" + itemId, Map.of("active", false), 200);
        assertThat(post(owner.token(), "/api/issues", body(1, "purpose", "SALE"), 409).get("code").asText())
                .isEqualTo("INACTIVE_TARGET");
    }

    @Test
    void qty_0_음수_소수4자리는_400() throws Exception {
        post(owner.token(), "/api/returns", body(0, "memo", "m"), 400);
        post(owner.token(), "/api/returns", body(-1, "memo", "m"), 400);
        post(owner.token(), "/api/returns", body("1.2345", "memo", "m"), 400);
        assertThat(ledgerRows()).isZero();
    }

    @Test
    void 반품_memo_없으면_400() throws Exception {
        post(owner.token(), "/api/returns", body(1), 400);
    }

    @Test
    void 폐기_OTHER_memo_없으면_400() throws Exception {
        openStock(mvc, owner.token(), itemId, warehouseId, "5");
        post(owner.token(), "/api/disposals", body(1, "reason", "OTHER"), 400);
        post(owner.token(), "/api/disposals", body(1, "reason", "OTHER", "memo", "쥐가 갉아먹음"), 201);
    }

    @Test
    void 출고_목적_누락은_400() throws Exception {
        openStock(mvc, owner.token(), itemId, warehouseId, "5");
        post(owner.token(), "/api/issues", body(1), 400);
    }
}
