package com.stockledger.domain.purchase;

import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createMember;
import static com.stockledger.support.TestFixtures.createSupplier;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.patchJson;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.postWithKey;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.domain.member.Role;
import com.stockledger.domain.purchase.dto.ReceiptLineRequest;
import com.stockledger.domain.purchase.dto.ReceiptRequest;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class PurchaseReceiptIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PurchaseReceivingService receivingService;

    Owner owner;
    long warehouseId;
    long beanId;
    long milkId;
    long poId;
    long beanLine;
    long milkLine;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        long supplierId = createSupplier(mvc, owner.token(), "원두상사");
        warehouseId = createWarehouse(mvc, owner.token(), "본점 창고");
        beanId = createItem(mvc, owner.token(), "BEAN-1", "원두");
        milkId = createItem(mvc, owner.token(), "MILK-1", "우유");
        JsonNode po = postJson(mvc, owner.token(), "/api/purchase-orders", Map.of("supplierId", supplierId,
                "warehouseId", warehouseId, "lines", List.of(Map.of("itemId", beanId, "qty", "10"),
                        Map.of("itemId", milkId, "qty", "5"))), 201);
        poId = po.get("id").asLong();
        beanLine = po.get("lines").get(0).get("lineId").asLong();
        milkLine = po.get("lines").get(1).get("lineId").asLong();
        postJson(mvc, owner.token(), "/api/purchase-orders/" + poId + "/confirm", Map.of(), 200);
    }

    private Map<String, Object> receiptBody(Object... lineAndQty) {
        List<Map<String, Object>> lines = new ArrayList<>();
        for (int i = 0; i < lineAndQty.length; i += 2) {
            lines.add(Map.of("lineId", lineAndQty[i], "qty", lineAndQty[i + 1]));
        }
        return Map.of("lines", lines, "memo", "오전 입고");
    }

    private JsonNode receive(String token, long po, int status, Object... lineAndQty) throws Exception {
        return postWithKey(mvc, token, "/api/purchase-orders/" + po + "/receipts", receiptBody(lineAndQty), newKey(),
                status);
    }

    private BigDecimal onHand(long itemId) {
        return jdbc.queryForObject("select on_hand from stock_balance where item_id = ? and warehouse_id = ?",
                BigDecimal.class, itemId, warehouseId);
    }

    private BigDecimal ledgerSum(String type, long itemId) {
        return jdbc.queryForObject("select coalesce(sum(qty), 0) from stock_ledger where type = ? and item_id = ?",
                BigDecimal.class, type, itemId);
    }

    private BigDecimal lineQty(String column, long lineId) {
        return jdbc.queryForObject("select " + column + " from purchase_order_line where id = ?", BigDecimal.class,
                lineId);
    }

    @Test
    void 부분입고_후_나머지_입고하면_RECEIVED() throws Exception {
        JsonNode first = receive(owner.token(), poId, 201, beanLine, "10", milkLine, "2");
        assertThat(first.get("status").asText()).isEqualTo("PARTIALLY_RECEIVED");
        assertThat(first.get("lines").get(1).get("remaining").decimalValue()).isEqualByComparingTo("3");

        JsonNode second = receive(owner.token(), poId, 201, milkLine, "3");
        assertThat(second.get("status").asText()).isEqualTo("RECEIVED");

        JsonNode detail = getJson(mvc, owner.token(), "/api/purchase-orders/" + poId, 200);
        assertThat(detail.get("status").asText()).isEqualTo("RECEIVED");
        assertThat(detail.get("lines").get(1).get("receivedQty").decimalValue()).isEqualByComparingTo("5");
        assertThat(detail.get("receipts")).hasSize(2);
        assertThat(detail.get("receipts").get(0).get("createdByName").asText()).isEqualTo("사장");
        assertThat(detail.get("receipts").get(0).get("lines")).hasSize(2);
        assertThat(detail.get("receipts").get(1).get("lines").get(0).get("qty").decimalValue())
                .isEqualByComparingTo("3");
    }

    @Test
    void 입고하면_재고와_원장_RECEIPT_ref_RECEIPT() throws Exception {
        JsonNode res = receive(owner.token(), poId, 201, beanLine, "4.5");
        assertThat(onHand(beanId)).isEqualByComparingTo("4.5");
        long ledgerId = res.get("lines").get(0).get("ledgerId").asLong();
        Map<String, Object> row = jdbc.queryForMap(
                "select type, qty, ref_type, ref_id, created_by, memo from stock_ledger where id = ?", ledgerId);
        assertThat(row.get("type")).isEqualTo("RECEIPT");
        assertThat((BigDecimal) row.get("qty")).isEqualByComparingTo("4.5");
        assertThat(row.get("ref_type")).isEqualTo("RECEIPT");
        assertThat(((Number) row.get("ref_id")).longValue()).isEqualTo(res.get("receiptId").asLong());
        assertThat(((Number) row.get("created_by")).longValue()).isEqualTo(owner.memberId());
        assertThat(row.get("memo")).isEqualTo("오전 입고");
        assertThat(jdbc.queryForObject("select ledger_id from receipt_line where receipt_id = ?", Long.class,
                res.get("receiptId").asLong())).isEqualTo(ledgerId);
    }

    @Test
    void 원장_RECEIPT_합은_줄_received_합() throws Exception {
        receive(owner.token(), poId, 201, beanLine, "3", milkLine, "1");
        receive(owner.token(), poId, 201, beanLine, "2.25");
        receive(owner.token(), poId, 400, beanLine, "5"); // 초과는 기록 없음
        assertThat(ledgerSum("RECEIPT", beanId)).isEqualByComparingTo(lineQty("received_qty", beanLine))
                .isEqualByComparingTo("5.25");
        assertThat(ledgerSum("RECEIPT", milkId)).isEqualByComparingTo(lineQty("received_qty", milkLine));
    }

    @Test
    void 초과입고_400() throws Exception {
        receive(owner.token(), poId, 201, beanLine, "8");
        JsonNode err = receive(owner.token(), poId, 400, beanLine, "2.001");
        assertThat(err.get("code").asText()).isEqualTo("RECEIPT_EXCEEDS_ORDER");
        // 한 요청 안의 같은 줄 두 번도 누적으로 검사
        receive(owner.token(), poId, 400, beanLine, "1.5", beanLine, "1");
        assertThat(onHand(beanId)).isEqualByComparingTo("8");
        assertThat(jdbc.queryForObject("select count(*) from receipt where po_id = ?", Integer.class, poId))
                .isEqualTo(1);
    }

    @Test
    void DRAFT_입고는_409() throws Exception {
        JsonNode draft = postJson(mvc, owner.token(), "/api/purchase-orders", Map.of("supplierId",
                createSupplier(mvc, owner.token(), "다른 공급처"), "warehouseId", warehouseId,
                "lines", List.of(Map.of("itemId", beanId, "qty", "1"))), 201);
        JsonNode err = receive(owner.token(), draft.get("id").asLong(), 409,
                draft.get("lines").get(0).get("lineId").asLong(), "1");
        assertThat(err.get("code").asText()).isEqualTo("INVALID_PO_STATUS");
    }

    @Test
    void 다른_발주서의_줄은_404() throws Exception {
        JsonNode other = postJson(mvc, owner.token(), "/api/purchase-orders", Map.of("supplierId",
                createSupplier(mvc, owner.token(), "다른 공급처"), "warehouseId", warehouseId,
                "lines", List.of(Map.of("itemId", beanId, "qty", "1"))), 201);
        JsonNode err = receive(owner.token(), poId, 404, other.get("lines").get(0).get("lineId").asLong(), "1");
        assertThat(err.get("code").asText()).isEqualTo("PO_LINE_NOT_FOUND");
    }

    @Test
    void 같은_키_재요청은_입고_1번() throws Exception {
        String key = newKey();
        String url = "/api/purchase-orders/" + poId + "/receipts";
        JsonNode first = postWithKey(mvc, owner.token(), url, receiptBody(beanLine, "4"), key, 201);
        JsonNode again = postWithKey(mvc, owner.token(), url, receiptBody(beanLine, "4"), key, 201);
        assertThat(again).isEqualTo(first);
        assertThat(onHand(beanId)).isEqualByComparingTo("4");
        assertThat(lineQty("received_qty", beanLine)).isEqualByComparingTo("4");
        postWithKey(mvc, owner.token(), url, receiptBody(beanLine, "5"), key, 422);
    }

    @Test
    void 키_없으면_400() throws Exception {
        postWithKey(mvc, owner.token(), "/api/purchase-orders/" + poId + "/receipts", receiptBody(beanLine, "1"),
                null, 400);
    }

    @Test
    void 다른_키_동시_입고_2건_중_하나는_409_PO_CONFLICT_원장_중복없음() throws Exception {
        LoginMember me = new LoginMember(owner.memberId(), owner.storeId(), Role.OWNER);
        ReceiptRequest all = new ReceiptRequest(List.of(new ReceiptLineRequest(beanLine, new BigDecimal("10"), null),
                new ReceiptLineRequest(milkLine, new BigDecimal("5"), null)), null);
        List<Throwable> failures = runConcurrently(2, () -> receivingService.receive(me, newKey(), poId, all));

        assertThat(failures).hasSize(1);
        assertThat(failures.get(0)).satisfiesAnyOf(
                e -> assertThat(e).isInstanceOf(ObjectOptimisticLockingFailureException.class),
                e -> assertThat(e).isInstanceOf(BusinessException.class)
                        .extracting(x -> ((BusinessException) x).getErrorCode())
                        .isEqualTo(ErrorCode.INVALID_PO_STATUS));
        assertThat(ledgerSum("RECEIPT", beanId)).isEqualByComparingTo("10");
        assertThat(onHand(beanId)).isEqualByComparingTo("10");
    }

    /** 상태가 바뀌지 않는 부분 입고끼리 겹쳐도 줄 수량이 유실되지 않는다(발주서 version을 항상 올림). */
    @Test
    void 다른_키_동시_부분입고도_줄수량과_원장이_일치() throws Exception {
        receive(owner.token(), poId, 201, beanLine, "1"); // PARTIALLY_RECEIVED
        LoginMember me = new LoginMember(owner.memberId(), owner.storeId(), Role.OWNER);
        ReceiptRequest some = new ReceiptRequest(List.of(new ReceiptLineRequest(beanLine, new BigDecimal("2"), null)),
                null);
        for (int round = 0; round < 3; round++) {
            runConcurrently(2, () -> receivingService.receive(me, newKey(), poId, some));
        }
        assertThat(ledgerSum("RECEIPT", beanId)).isEqualByComparingTo(lineQty("received_qty", beanLine));
        assertThat(onHand(beanId)).isEqualByComparingTo(lineQty("received_qty", beanLine));
    }

    @Test
    void staff_입고_가능() throws Exception {
        String staff = createMember(mvc, owner.token(), "STAFF");
        assertThat(receive(staff, poId, 201, beanLine, "1").get("status").asText())
                .isEqualTo("PARTIALLY_RECEIVED");
    }

    @Test
    void 다른_매장_발주서_404() throws Exception {
        Owner other = signup(mvc);
        JsonNode err = receive(other.token(), poId, 404, beanLine, "1");
        assertThat(err.get("code").asText()).isEqualTo("PURCHASE_ORDER_NOT_FOUND");
    }

    @Test
    void 비활성_품목도_입고_가능() throws Exception {
        patchJson(mvc, owner.token(), "/api/items/" + beanId, Map.of("active", false), 200);
        receive(owner.token(), poId, 201, beanLine, "10");
        assertThat(onHand(beanId)).isEqualByComparingTo("10");
    }

    @Test
    void RECEIPT_원장_정정은_409_REVERSE_NOT_ALLOWED() throws Exception {
        long ledgerId = receive(owner.token(), poId, 201, beanLine, "3").get("lines").get(0).get("ledgerId")
                .asLong();
        JsonNode err = postWithKey(mvc, owner.token(), "/api/ledger/" + ledgerId + "/reverse", Map.of(), newKey(),
                409);
        assertThat(err.get("code").asText()).isEqualTo("REVERSE_NOT_ALLOWED");
        assertThat(onHand(beanId)).isEqualByComparingTo("3");
    }

    @Test
    void 마감하면_CLOSED_잔량_유지() throws Exception {
        receive(owner.token(), poId, 201, beanLine, "4");
        JsonNode closed = postJson(mvc, owner.token(), "/api/purchase-orders/" + poId + "/close", Map.of(), 200);
        assertThat(closed.get("status").asText()).isEqualTo("CLOSED");
        assertThat(closed.get("lines").get(0).get("remaining").decimalValue()).isEqualByComparingTo("6");
        receive(owner.token(), poId, 409, beanLine, "1");
    }

    /** 같은 시점에 출발시킨 작업들의 실패 목록(원인 예외). */
    private static List<Throwable> runConcurrently(int n, Callable<?> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<Throwable> failures = new ArrayList<>();
            for (Future<?> f : futures) {
                try {
                    f.get();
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
