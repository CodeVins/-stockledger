package com.stockledger.domain.transfer;

import static com.stockledger.domain.transfer.TransferFixtures.action;
import static com.stockledger.domain.transfer.TransferFixtures.dec;
import static com.stockledger.domain.transfer.TransferFixtures.request;
import static com.stockledger.domain.transfer.TransferFixtures.stockRow;
import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createMember;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.openStock;
import static com.stockledger.support.TestFixtures.patchJson;
import static com.stockledger.support.TestFixtures.postWithKey;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.domain.member.Role;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import com.stockledger.global.security.LoginMember;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;

/** 기본 데이터: 본점 원두 10·우유 5, 본점 → 1호점 원두 4·우유 2 요청(REQUESTED). */
@IntegrationTest
class TransferShipReceiveIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransferService transferService;

    Owner owner;
    long main;
    long branch;
    long bean;
    long milk;
    long transferId;
    long beanLine;
    long milkLine;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        main = createWarehouse(mvc, owner.token(), "본점");
        branch = createWarehouse(mvc, owner.token(), "1호점");
        bean = createItem(mvc, owner.token(), "BEAN", "원두");
        milk = createItem(mvc, owner.token(), "MILK", "우유");
        openStock(mvc, owner.token(), bean, main, "10");
        openStock(mvc, owner.token(), milk, main, "5");
        JsonNode t = request(mvc, owner.token(), 201, main, branch, bean, "4", milk, "2");
        transferId = t.get("id").asLong();
        beanLine = t.get("lines").get(0).get("lineId").asLong();
        milkLine = t.get("lines").get(1).get("lineId").asLong();
    }

    private JsonNode ship(int status) throws Exception {
        return action(mvc, owner.token(), transferId, "ship", status);
    }

    private JsonNode receive(String token, int status, Object... lineAndQty) throws Exception {
        List<Map<String, Object>> lines = new ArrayList<>();
        for (int i = 0; i < lineAndQty.length; i += 2) {
            lines.add(Map.of("lineId", lineAndQty[i], "receivedQty", lineAndQty[i + 1]));
        }
        return postWithKey(mvc, token, "/api/transfers/" + transferId + "/receive",
                Map.of("lines", lines, "memo", "1호점 수령"), newKey(), status);
    }

    private BigDecimal balance(String column, long item, long warehouse) {
        return jdbc.queryForObject("select " + column + " from stock_balance where item_id = ? and warehouse_id = ?",
                BigDecimal.class, item, warehouse);
    }

    /** 모든 창고의 실재고 합 + 이동중 합. */
    private BigDecimal total(long item) {
        return jdbc.queryForObject("select sum(on_hand + in_transit) from stock_balance where item_id = ?",
                BigDecimal.class, item);
    }

    private BigDecimal ledgerSum(long item, long warehouse) {
        return jdbc.queryForObject(
                "select coalesce(sum(qty), 0) from stock_ledger where item_id = ? and warehouse_id = ?",
                BigDecimal.class, item, warehouse);
    }

    private List<Map<String, Object>> transferLedger(long item) {
        return jdbc.queryForList("""
                select warehouse_id, type, reason, qty, ref_type, ref_id, memo from stock_ledger
                where item_id = ? and ref_type = 'TRANSFER' order by id
                """, item);
    }

    @Test
    void 출발하면_출발창고_실재고_할당_감소_원장_TRANSFER_OUT_도착창고_이동중_증가() throws Exception {
        JsonNode res = ship(200);
        assertThat(res.get("status").asText()).isEqualTo("SHIPPED");
        assertThat(res.get("shippedByName").asText()).isEqualTo("사장");
        assertThat(balance("on_hand", bean, main)).isEqualByComparingTo("6");
        assertThat(balance("allocated", bean, main)).isEqualByComparingTo("0");
        assertThat(balance("in_transit", bean, branch)).isEqualByComparingTo("4");
        assertThat(balance("on_hand", bean, branch)).isEqualByComparingTo("0");

        List<Map<String, Object>> rows = transferLedger(bean);
        assertThat(rows).hasSize(1);
        assertThat(((Number) rows.get(0).get("warehouse_id")).longValue()).isEqualTo(main);
        assertThat(rows.get(0).get("type")).isEqualTo("TRANSFER_OUT");
        assertThat((BigDecimal) rows.get(0).get("qty")).isEqualByComparingTo("-4");
        assertThat(((Number) rows.get(0).get("ref_id")).longValue()).isEqualTo(transferId);
    }

    @Test
    void 도착창고에_잔액행이_없어도_출발하면_생기고_현재고에_보인다() throws Exception {
        assertThat(stockRow(mvc, owner.token(), bean, branch)).isNull();
        ship(200);
        JsonNode row = stockRow(mvc, owner.token(), bean, branch);
        assertThat(dec(row, "inTransit")).isEqualByComparingTo("4");
        assertThat(dec(row, "onHand")).isEqualByComparingTo("0");
    }

    @Test
    void 전량_도착하면_도착창고_실재고_증가_이동중_0_원장_TRANSFER_IN() throws Exception {
        ship(200);
        JsonNode res = receive(owner.token(), 200, beanLine, "4", milkLine, "2");
        assertThat(res.get("status").asText()).isEqualTo("RECEIVED");
        assertThat(res.get("lines").get(0).get("lostQty").decimalValue()).isEqualByComparingTo("0");
        assertThat(balance("on_hand", bean, branch)).isEqualByComparingTo("4");
        assertThat(balance("in_transit", bean, branch)).isEqualByComparingTo("0");
        assertThat(balance("on_hand", milk, branch)).isEqualByComparingTo("2");
        List<Map<String, Object>> rows = transferLedger(bean);
        assertThat(rows).extracting(r -> r.get("type")).containsExactly("TRANSFER_OUT", "TRANSFER_IN");
        assertThat(rows.get(1).get("memo")).isEqualTo("1호점 수령");
    }

    @Test
    void 일부_손실_도착() throws Exception {
        ship(200);
        JsonNode res = receive(owner.token(), 200, beanLine, "3", milkLine, "2");
        assertThat(res.get("lines").get(0).get("receivedQty").decimalValue()).isEqualByComparingTo("3");
        assertThat(res.get("lines").get(0).get("lostQty").decimalValue()).isEqualByComparingTo("1");
        assertThat(balance("on_hand", bean, branch)).isEqualByComparingTo("3");
        assertThat(balance("in_transit", bean, branch)).isEqualByComparingTo("0");

        List<Map<String, Object>> rows = transferLedger(bean);
        assertThat(rows).extracting(r -> r.get("type")).containsExactly("TRANSFER_OUT", "TRANSFER_IN", "ADJUSTMENT");
        assertThat((BigDecimal) rows.get(1).get("qty")).isEqualByComparingTo("4");
        assertThat(rows.get(2).get("reason")).isEqualTo("TRANSIT_LOSS");
        assertThat((BigDecimal) rows.get(2).get("qty")).isEqualByComparingTo("-1");
        assertThat(transferLedger(milk)).extracting(r -> r.get("type")).containsExactly("TRANSFER_OUT", "TRANSFER_IN");

        JsonNode list = getJson(mvc, owner.token(), "/api/transfers", 200);
        assertThat(list.get("content").get(0).get("hasLoss").asBoolean()).isTrue();
    }

    @Test
    void 전량_손실_도착() throws Exception {
        ship(200);
        receive(owner.token(), 200, beanLine, "0", milkLine, "2");
        assertThat(balance("on_hand", bean, branch)).isEqualByComparingTo("0");
        assertThat(balance("in_transit", bean, branch)).isEqualByComparingTo("0");
        assertThat(transferLedger(bean)).extracting(r -> ((BigDecimal) r.get("qty")).toPlainString())
                .containsExactly("-4.000", "4.000", "-4.000");
    }

    @Test
    void 받은_수량_초과_400() throws Exception {
        ship(200);
        assertThat(receive(owner.token(), 400, beanLine, "4.001", milkLine, "2").get("code").asText())
                .isEqualTo("RECEIVED_EXCEEDS_SHIPPED");
        assertThat(balance("in_transit", bean, branch)).isEqualByComparingTo("4");
    }

    @Test
    void 빠진_줄이나_중복_줄은_400() throws Exception {
        ship(200);
        receive(owner.token(), 400, beanLine, "4");
        receive(owner.token(), 400, beanLine, "4", beanLine, "4", milkLine, "2");
        receive(owner.token(), 400, beanLine, "-1", milkLine, "2");
        receive(owner.token(), 400);
    }

    @Test
    void 보존_법칙() throws Exception {
        assertThat(total(bean)).isEqualByComparingTo("10");
        ship(200);
        assertThat(total(bean)).isEqualByComparingTo("10");
        receive(owner.token(), 200, beanLine, "3", milkLine, "2");
        assertThat(total(bean)).isEqualByComparingTo("9"); // 손실 1
        assertThat(total(milk)).isEqualByComparingTo("5");
    }

    @Test
    void 이동이_끝나면_창고별_원장합은_실재고() throws Exception {
        ship(200);
        receive(owner.token(), 200, beanLine, "3", milkLine, "1.5");
        for (long item : new long[]{bean, milk}) {
            for (long wh : new long[]{main, branch}) {
                assertThat(ledgerSum(item, wh)).isEqualByComparingTo(balance("on_hand", item, wh));
            }
        }
    }

    @Test
    void 요청전_상태_도착은_409_출발한_이동_취소는_409_수량불변() throws Exception {
        assertThat(receive(owner.token(), 409, beanLine, "4", milkLine, "2").get("code").asText())
                .isEqualTo("INVALID_TRANSFER_STATUS");
        ship(200);
        assertThat(action(mvc, owner.token(), transferId, "cancel", 409).get("code").asText())
                .isEqualTo("INVALID_TRANSFER_STATUS");
        ship(409);
        assertThat(balance("allocated", bean, main)).isEqualByComparingTo("0");
        assertThat(balance("in_transit", bean, branch)).isEqualByComparingTo("4");
        assertThat(balance("on_hand", bean, main)).isEqualByComparingTo("6");
    }

    @Test
    void 요청후_비활성이_돼도_출발_도착_성공() throws Exception {
        patchJson(mvc, owner.token(), "/api/items/" + bean, Map.of("active", false), 200);
        patchJson(mvc, owner.token(), "/api/warehouses/" + main, Map.of("active", false), 200);
        ship(200);
        patchJson(mvc, owner.token(), "/api/warehouses/" + branch, Map.of("active", false), 200);
        receive(owner.token(), 200, beanLine, "4", milkLine, "2");
        assertThat(balance("on_hand", bean, branch)).isEqualByComparingTo("4");
    }

    @Test
    void 같은_키_출발_재요청은_1번() throws Exception {
        String key = newKey();
        String url = "/api/transfers/" + transferId + "/ship";
        JsonNode first = postWithKey(mvc, owner.token(), url, Map.of(), key, 200);
        assertThat(postWithKey(mvc, owner.token(), url, Map.of(), key, 200)).isEqualTo(first);
        assertThat(transferLedger(bean)).hasSize(1);
        assertThat(balance("in_transit", bean, branch)).isEqualByComparingTo("4");
    }

    @Test
    void 다른_키_동시_출발_2건_중_하나는_409() throws Exception {
        LoginMember me = new LoginMember(owner.memberId(), owner.storeId(), Role.OWNER);
        List<Throwable> failures = runConcurrently(List.of(
                () -> transferService.ship(me, newKey(), transferId),
                () -> transferService.ship(me, newKey(), transferId)));
        assertThat(failures).hasSize(1);
        assertThat(failures.get(0)).satisfiesAnyOf(
                e -> assertThat(e).isInstanceOf(ObjectOptimisticLockingFailureException.class),
                e -> assertThat(e).isInstanceOf(BusinessException.class)
                        .extracting(x -> ((BusinessException) x).getErrorCode())
                        .isEqualTo(ErrorCode.INVALID_TRANSFER_STATUS));
        assertThat(transferLedger(bean)).hasSize(1);
        assertThat(balance("in_transit", bean, branch)).isEqualByComparingTo("4");
    }

    @Test
    void 반대방향_동시_출발에도_교착없음() throws Exception {
        openStock(mvc, owner.token(), bean, branch, "100");
        openStock(mvc, owner.token(), milk, branch, "100");
        postWithKey(mvc, owner.token(), "/api/returns",
                Map.of("itemId", bean, "warehouseId", main, "qty", "100", "memo", "보충"), newKey(), 201);
        postWithKey(mvc, owner.token(), "/api/returns",
                Map.of("itemId", milk, "warehouseId", main, "qty", "100", "memo", "보충"), newKey(), 201);
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            ids.add(request(mvc, owner.token(), 201, main, branch, bean, "1", milk, "1").get("id").asLong());
            ids.add(request(mvc, owner.token(), 201, branch, main, milk, "1", bean, "1").get("id").asLong());
        }
        LoginMember me = new LoginMember(owner.memberId(), owner.storeId(), Role.OWNER);
        List<Callable<?>> tasks = new ArrayList<>();
        for (Long id : ids) {
            tasks.add(() -> transferService.ship(me, newKey(), id));
        }
        assertThat(runConcurrently(tasks)).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from transfer where id in (" + String.join(",",
                ids.stream().map(String::valueOf).toList()) + ") and status = 'SHIPPED'", Integer.class))
                .isEqualTo(20);
    }

    @Test
    void 이동_원장_정정은_409_REVERSE_NOT_ALLOWED() throws Exception {
        ship(200);
        long ledgerId = jdbc.queryForObject(
                "select id from stock_ledger where ref_type = 'TRANSFER' and item_id = ?", Long.class, bean);
        assertThat(postWithKey(mvc, owner.token(), "/api/ledger/" + ledgerId + "/reverse", Map.of(), newKey(), 409)
                .get("code").asText()).isEqualTo("REVERSE_NOT_ALLOWED");
    }

    @Test
    void staff_출발_도착_가능() throws Exception {
        String staff = createMember(mvc, owner.token(), "STAFF");
        action(mvc, staff, transferId, "ship", 200);
        assertThat(receive(staff, 200, beanLine, "4", milkLine, "2").get("receivedByName").asText())
                .isEqualTo("직원");
    }

    private static List<Throwable> runConcurrently(List<Callable<?>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (Callable<?> task : tasks) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<Throwable> failures = new ArrayList<>();
            for (Future<?> f : futures) {
                try {
                    f.get(60, TimeUnit.SECONDS);
                } catch (ExecutionException e) {
                    failures.add(e.getCause());
                }
            }
            return failures;
        } finally {
            pool.shutdownNow();
        }
    }
}
