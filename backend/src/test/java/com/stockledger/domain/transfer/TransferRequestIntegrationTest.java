package com.stockledger.domain.transfer;

import static com.stockledger.domain.transfer.TransferFixtures.action;
import static com.stockledger.domain.transfer.TransferFixtures.dec;
import static com.stockledger.domain.transfer.TransferFixtures.request;
import static com.stockledger.domain.transfer.TransferFixtures.requestBody;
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
import com.stockledger.domain.purchase.PurchaseOrder;
import com.stockledger.global.exception.ErrorCode;
import com.stockledger.global.exception.GlobalExceptionHandler;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class TransferRequestIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    Owner owner;
    long main;
    long branch;
    long bean;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        main = createWarehouse(mvc, owner.token(), "본점");
        branch = createWarehouse(mvc, owner.token(), "1호점");
        bean = createItem(mvc, owner.token(), "BEAN", "원두");
        openStock(mvc, owner.token(), bean, main, "10");
    }

    private int ledgerRows() {
        return jdbc.queryForObject("select count(*) from stock_ledger where item_id = ?", Integer.class, bean);
    }

    private JsonNode issue(String qty, int status) throws Exception {
        return postWithKey(mvc, owner.token(), "/api/issues",
                Map.of("itemId", bean, "warehouseId", main, "qty", qty, "purpose", "SALE"), newKey(), status);
    }

    @Test
    void 요청하면_REQUESTED_출발창고_할당_증가_원장없음() throws Exception {
        JsonNode res = request(mvc, owner.token(), 201, main, branch, bean, "4");
        assertThat(res.get("status").asText()).isEqualTo("REQUESTED");
        assertThat(res.get("lines").get(0).get("qty").decimalValue()).isEqualByComparingTo("4");
        assertThat(res.get("lines").get(0).get("receivedQty").isNull()).isTrue();

        JsonNode row = stockRow(mvc, owner.token(), bean, main);
        assertThat(dec(row, "onHand")).isEqualByComparingTo("10");
        assertThat(dec(row, "allocated")).isEqualByComparingTo("4");
        assertThat(dec(row, "available")).isEqualByComparingTo("6");
        assertThat(ledgerRows()).isEqualTo(1); // 초기재고만
    }

    @Test
    void 요청_후_출고는_할당분을_가져가지_못한다() throws Exception {
        request(mvc, owner.token(), 201, main, branch, bean, "8");
        assertThat(issue("3", 409).get("code").asText()).isEqualTo("INSUFFICIENT_STOCK");
        issue("2", 201);
    }

    @Test
    void 같은_출발창고_두번째_요청은_할당_누적으로_409() throws Exception {
        request(mvc, owner.token(), 201, main, branch, bean, "6");
        JsonNode err = request(mvc, owner.token(), 409, main, branch, bean, "5");
        assertThat(err.get("code").asText()).isEqualTo("INSUFFICIENT_STOCK");
        assertThat(dec(stockRow(mvc, owner.token(), bean, main), "allocated")).isEqualByComparingTo("6");
        assertThat(jdbc.queryForObject("select count(*) from transfer where store_id = ?", Integer.class,
                owner.storeId())).isEqualTo(1);
    }

    @Test
    void 같은_창고면_400_SAME_WAREHOUSE_TRANSFER() throws Exception {
        assertThat(request(mvc, owner.token(), 400, main, main, bean, "1").get("code").asText())
                .isEqualTo("SAME_WAREHOUSE_TRANSFER");
    }

    @Test
    void 같은_품목_중복줄_400() throws Exception {
        assertThat(request(mvc, owner.token(), 400, main, branch, bean, "1", bean, "2").get("code").asText())
                .isEqualTo("INVALID_INPUT");
    }

    @Test
    void 수량_규칙_위반_400() throws Exception {
        request(mvc, owner.token(), 400, main, branch, bean, "0");
        request(mvc, owner.token(), 400, main, branch, bean, "1.0001");
        request(mvc, owner.token(), 400, main, branch);
    }

    @Test
    void 비활성_품목이나_창고면_409() throws Exception {
        patchJson(mvc, owner.token(), "/api/warehouses/" + branch, Map.of("active", false), 200);
        assertThat(request(mvc, owner.token(), 409, main, branch, bean, "1").get("code").asText())
                .isEqualTo("INACTIVE_TARGET");
        patchJson(mvc, owner.token(), "/api/warehouses/" + branch, Map.of("active", true), 200);
        patchJson(mvc, owner.token(), "/api/items/" + bean, Map.of("active", false), 200);
        request(mvc, owner.token(), 409, main, branch, bean, "1");
    }

    @Test
    void 다른_매장_창고_품목이면_404() throws Exception {
        Owner other = signup(mvc);
        long otherWh = createWarehouse(mvc, other.token(), "남의 창고");
        long otherItem = createItem(mvc, other.token(), "X", "남의 품목");
        request(mvc, owner.token(), 404, main, otherWh, bean, "1");
        request(mvc, owner.token(), 404, main, branch, otherItem, "1");
    }

    @Test
    void 취소하면_CANCELED_할당_해제() throws Exception {
        long id = request(mvc, owner.token(), 201, main, branch, bean, "4").get("id").asLong();
        JsonNode res = action(mvc, owner.token(), id, "cancel", 200);
        assertThat(res.get("status").asText()).isEqualTo("CANCELED");
        assertThat(res.get("canceledByName").asText()).isEqualTo("사장");
        assertThat(dec(stockRow(mvc, owner.token(), bean, main), "allocated")).isEqualByComparingTo("0");
        action(mvc, owner.token(), id, "cancel", 409);
    }

    @Test
    void staff는_요청_가능_취소_403() throws Exception {
        String staff = createMember(mvc, owner.token(), "STAFF");
        long id = request(mvc, staff, 201, main, branch, bean, "1").get("id").asLong();
        action(mvc, staff, id, "cancel", 403);
        String manager = createMember(mvc, owner.token(), "MANAGER");
        action(mvc, manager, id, "cancel", 200);
    }

    @Test
    void 다른_매장_이동_404_목록에도_없음() throws Exception {
        long id = request(mvc, owner.token(), 201, main, branch, bean, "1").get("id").asLong();
        Owner other = signup(mvc);
        assertThat(getJson(mvc, other.token(), "/api/transfers/" + id, 404).get("code").asText())
                .isEqualTo("TRANSFER_NOT_FOUND");
        action(mvc, other.token(), id, "cancel", 404);
        assertThat(getJson(mvc, other.token(), "/api/transfers", 200).get("content")).isEmpty();
    }

    @Test
    void 같은_키_재요청은_할당_1번() throws Exception {
        String key = newKey();
        Map<String, Object> body = requestBody(main, branch, bean, "3");
        JsonNode first = postWithKey(mvc, owner.token(), "/api/transfers", body, key, 201);
        assertThat(postWithKey(mvc, owner.token(), "/api/transfers", body, key, 201)).isEqualTo(first);
        assertThat(dec(stockRow(mvc, owner.token(), bean, main), "allocated")).isEqualByComparingTo("3");
    }

    @Test
    void 키_없으면_400() throws Exception {
        postWithKey(mvc, owner.token(), "/api/transfers", requestBody(main, branch, bean, "1"), null, 400);
    }

    @Test
    void 목록_상태_창고_필터_최신순() throws Exception {
        long first = request(mvc, owner.token(), 201, main, branch, bean, "1").get("id").asLong();
        long second = request(mvc, owner.token(), 201, main, branch, bean, "1").get("id").asLong();
        action(mvc, owner.token(), first, "cancel", 200);
        openStock(mvc, owner.token(), bean, branch, "5");
        long reverse = request(mvc, owner.token(), 201, branch, main, bean, "1").get("id").asLong();

        JsonNode all = getJson(mvc, owner.token(), "/api/transfers", 200);
        assertThat(all.get("content")).extracting(n -> n.get("id").asLong()).containsExactly(reverse, second, first);
        JsonNode top = all.get("content").get(0);
        assertThat(top.get("fromWarehouseName").asText()).isEqualTo("1호점");
        assertThat(top.get("toWarehouseName").asText()).isEqualTo("본점");
        assertThat(top.get("lineCount").asInt()).isEqualTo(1);
        assertThat(top.get("hasLoss").asBoolean()).isFalse();

        assertThat(getJson(mvc, owner.token(), "/api/transfers?status=CANCELED", 200).get("content"))
                .extracting(n -> n.get("id").asLong()).containsExactly(first);
        assertThat(getJson(mvc, owner.token(), "/api/transfers?fromWarehouseId=" + branch, 200).get("content"))
                .extracting(n -> n.get("id").asLong()).containsExactly(reverse);
        assertThat(getJson(mvc, owner.token(), "/api/transfers?toWarehouseId=" + branch, 200)
                .get("totalElements").asLong()).isEqualTo(2);
    }

    @Test
    void 상세에_창고_품목_처리자_이름() throws Exception {
        long id = request(mvc, owner.token(), 201, main, branch, bean, "2").get("id").asLong();
        JsonNode d = getJson(mvc, owner.token(), "/api/transfers/" + id, 200);
        assertThat(d.get("fromWarehouseName").asText()).isEqualTo("본점");
        assertThat(d.get("toWarehouseName").asText()).isEqualTo("1호점");
        assertThat(d.get("memo").asText()).isEqualTo("주간 이동");
        assertThat(d.get("requestedByName").asText()).isEqualTo("사장");
        assertThat(d.get("requestedAt").isNull()).isFalse();
        assertThat(d.get("shippedAt").isNull()).isTrue();
        assertThat(d.get("lines").get(0).get("sku").asText()).isEqualTo("BEAN");
        assertThat(d.get("lines").get(0).get("itemName").asText()).isEqualTo("원두");
    }

    @Test
    void 낙관적_락_실패는_이동이면_TRANSFER_CONFLICT() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        var transfer = handler.handleOptimisticLock(new ObjectOptimisticLockingFailureException(Transfer.class, 1L));
        assertThat(transfer.getStatusCode().value()).isEqualTo(409);
        assertThat(transfer.getBody().code()).isEqualTo(ErrorCode.TRANSFER_CONFLICT.name());
        var po = handler.handleOptimisticLock(new ObjectOptimisticLockingFailureException(PurchaseOrder.class, 1L));
        assertThat(po.getBody().code()).isEqualTo(ErrorCode.PO_CONFLICT.name());
    }
}
