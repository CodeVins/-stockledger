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
import com.stockledger.domain.stock.dto.ReverseRequest;
import com.stockledger.global.security.LoginMember;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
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
class StockReversalIntegrationTest {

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
        openStock(mvc, owner.token(), itemId, warehouseId, "10");
    }

    private long issue(String qty) throws Exception {
        return postWithKey(mvc, owner.token(), "/api/issues",
                Map.of("itemId", itemId, "warehouseId", warehouseId, "qty", qty, "purpose", "SALE"), newKey(), 201)
                .get("ledgerId").asLong();
    }

    private JsonNode reverse(String token, long ledgerId, int status) throws Exception {
        return postWithKey(mvc, token, "/api/ledger/" + ledgerId + "/reverse", Map.of("memo", "수량 오입력"),
                newKey(), status);
    }

    @Test
    void 출고를_정정하면_재고가_돌아온다() throws Exception {
        long issued = issue("3");
        JsonNode res = reverse(owner.token(), issued, 201);
        assertThat(res.get("onHand").decimalValue()).isEqualByComparingTo("10");
        assertThat(res.get("type").asText()).isEqualTo("ISSUE");
        assertThat(res.get("qty").decimalValue()).isEqualByComparingTo("3");

        Map<String, Object> row = jdbc.queryForMap("select reason, reversal_of, memo from stock_ledger where id = ?",
                res.get("ledgerId").asLong());
        assertThat(row.get("reason")).isEqualTo("CORRECTION");
        assertThat(((Number) row.get("reversal_of")).longValue()).isEqualTo(issued);
        assertThat(row.get("memo")).isEqualTo("수량 오입력");
    }

    @Test
    void 두번_정정은_409_ALREADY_REVERSED() throws Exception {
        long issued = issue("3");
        reverse(owner.token(), issued, 201);
        assertThat(reverse(owner.token(), issued, 409).get("code").asText()).isEqualTo("ALREADY_REVERSED");
    }

    @Test
    void 정정_행은_정정_불가_409() throws Exception {
        long correction = reverse(owner.token(), issue("3"), 201).get("ledgerId").asLong();
        assertThat(reverse(owner.token(), correction, 409).get("code").asText())
                .isEqualTo("CANNOT_REVERSE_CORRECTION");
    }

    @Test
    void 동시에_두번_정정해도_정정_행은_1개() throws Exception {
        long issued = issue("3");
        LoginMember me = new LoginMember(owner.memberId(), owner.storeId(), Role.OWNER);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Boolean> task = () -> {
            start.await();
            try {
                movementService.reverse(me, newKey(), issued, new ReverseRequest(null));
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
        assertThat(jdbc.queryForObject("select count(*) from stock_ledger where reversal_of = ?", Integer.class,
                issued)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select on_hand from stock_balance where item_id = ?",
                java.math.BigDecimal.class, itemId)).isEqualByComparingTo("10");
    }

    @Test
    void 반품_정정으로_가용이_음수가_되면_409() throws Exception {
        long returned = postWithKey(mvc, owner.token(), "/api/returns",
                Map.of("itemId", itemId, "warehouseId", warehouseId, "qty", 1, "memo", "반품"), newKey(), 201)
                .get("ledgerId").asLong();
        issue("11");
        assertThat(reverse(owner.token(), returned, 409).get("code").asText()).isEqualTo("INSUFFICIENT_STOCK");
    }

    @Test
    void staff는_403() throws Exception {
        long issued = issue("1");
        String staff = createMember(mvc, owner.token(), "STAFF");
        reverse(staff, issued, 403);
    }

    @Test
    void 다른_매장_원장은_404() throws Exception {
        long issued = issue("1");
        Owner other = signup(mvc);
        assertThat(reverse(other.token(), issued, 404).get("code").asText()).isEqualTo("LEDGER_NOT_FOUND");
    }

    @Test
    void 비활성_품목도_정정은_가능() throws Exception {
        long issued = issue("2");
        patchJson(mvc, owner.token(), "/api/items/" + itemId, Map.of("active", false), 200);
        assertThat(reverse(owner.token(), issued, 201).get("onHand").decimalValue()).isEqualByComparingTo("10");
    }
}
