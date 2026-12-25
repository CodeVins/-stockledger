package com.stockledger.domain.purchase;

import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createMember;
import static com.stockledger.support.TestFixtures.createSupplier;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.openStock;
import static com.stockledger.support.TestFixtures.patchJson;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.postWithKey;
import static com.stockledger.support.TestFixtures.putJson;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 안전재고 미달 자동 발주 초안. 기본 데이터(매장 A):
 * 원두@본점(공급처 갑, 안전 10, 현재 3) 미달 · 우유@본점(갑, 안전 5, 현재 5) 미달 아님 ·
 * 시럽@본점(공급처 을, 안전 2, 현재 0) 미달 · 원두@2호점(갑, 안전 4, 현재 1) 미달.
 */
@IntegrationTest
class AutoReorderServiceTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AutoReorderService autoReorderService;

    Owner owner;
    long supplierA;
    long supplierB;
    long main;
    long second;
    long bean;
    long milk;
    long syrup;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        supplierA = createSupplier(mvc, owner.token(), "갑상사");
        supplierB = createSupplier(mvc, owner.token(), "을상사");
        main = createWarehouse(mvc, owner.token(), "본점");
        second = createWarehouse(mvc, owner.token(), "2호점");
        bean = createItem(mvc, owner.token(), "BEAN", "원두");
        milk = createItem(mvc, owner.token(), "MILK", "우유");
        syrup = createItem(mvc, owner.token(), "SYRUP", "시럽");
        policy(owner, bean, main, supplierA, "10", "20");
        policy(owner, milk, main, supplierA, "5", "6");
        policy(owner, syrup, main, supplierB, "2", "3.5");
        policy(owner, bean, second, supplierA, "4", "8");
        openStock(mvc, owner.token(), bean, main, "3");
        openStock(mvc, owner.token(), milk, main, "5");
        openStock(mvc, owner.token(), bean, second, "1");
    }

    private void policy(Owner o, long item, long warehouse, long supplier, String safety, String reorder)
            throws Exception {
        putJson(mvc, o.token(), "/api/items/" + item + "/policies/" + warehouse,
                Map.of("supplierId", supplier, "safetyStock", safety, "reorderQty", reorder), 200);
    }

    private record AutoLine(long poId, long supplierId, long warehouseId, long itemId, BigDecimal qty,
                            String status, boolean autoOpen) {
    }

    private List<AutoLine> autoLines() {
        return jdbc.query("""
                select po.id, po.supplier_id, po.warehouse_id, pol.item_id, pol.ordered_qty, po.status, pol.auto_open
                from purchase_order po join purchase_order_line pol on pol.po_id = po.id
                where po.store_id = ? and po.auto_generated
                order by po.id, pol.item_id
                """, (rs, i) -> new AutoLine(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4),
                rs.getBigDecimal(5), rs.getString(6), rs.getBoolean(7)), owner.storeId());
    }

    @Test
    void 미달_품목만_공급처_창고별로_묶인다() {
        List<Long> ids = autoReorderService.draftFor(owner.storeId());
        assertThat(ids).hasSize(3); // (갑, 본점) (갑, 2호점) (을, 본점)

        List<AutoLine> lines = autoLines();
        assertThat(lines).extracting(AutoLine::itemId).doesNotContain(milk);
        assertThat(lines).hasSize(3).allSatisfy(l -> {
            assertThat(l.status()).isEqualTo("DRAFT");
            assertThat(l.autoOpen()).isTrue();
        });
        AutoLine beanMain = lines.stream().filter(l -> l.itemId() == bean && l.warehouseId() == main).findFirst()
                .orElseThrow();
        assertThat(beanMain.supplierId()).isEqualTo(supplierA);
        assertThat(beanMain.qty()).isEqualByComparingTo("20");
        AutoLine syrupLine = lines.stream().filter(l -> l.itemId() == syrup).findFirst().orElseThrow();
        assertThat(syrupLine.supplierId()).isEqualTo(supplierB);
        assertThat(syrupLine.qty()).isEqualByComparingTo("3.5");
        assertThat(syrupLine.poId()).isNotEqualTo(beanMain.poId());

        Map<String, Object> po = jdbc.queryForMap("select created_by, memo from purchase_order where id = ?",
                ids.get(0));
        assertThat(po.get("created_by")).isNull();
        assertThat((String) po.get("memo")).startsWith("자동 생성 ");
    }

    @Test
    void 같은_품목_두_창고_미달이면_창고별_발주서() {
        autoReorderService.draftFor(owner.storeId());
        List<AutoLine> beans = autoLines().stream().filter(l -> l.itemId() == bean).toList();
        assertThat(beans).extracting(AutoLine::warehouseId).containsExactlyInAnyOrder(main, second);
        assertThat(beans.get(0).poId()).isNotEqualTo(beans.get(1).poId());
    }

    @Test
    void 진행중_수동발주가_있으면_건너뜀() throws Exception {
        postJson(mvc, owner.token(), "/api/purchase-orders", Map.of("supplierId", supplierA, "warehouseId", main,
                "lines", List.of(Map.of("itemId", bean, "qty", "1"))), 201);
        autoReorderService.draftFor(owner.storeId());
        assertThat(autoLines()).noneMatch(l -> l.itemId() == bean && l.warehouseId() == main)
                .anyMatch(l -> l.itemId() == bean && l.warehouseId() == second);
    }

    @Test
    void 종료된_수동발주는_막지_않음() throws Exception {
        long id = postJson(mvc, owner.token(), "/api/purchase-orders", Map.of("supplierId", supplierA,
                "warehouseId", main, "lines", List.of(Map.of("itemId", bean, "qty", "1"))), 201).get("id").asLong();
        postJson(mvc, owner.token(), "/api/purchase-orders/" + id + "/cancel", Map.of(), 200);
        autoReorderService.draftFor(owner.storeId());
        assertThat(autoLines()).anyMatch(l -> l.itemId() == bean && l.warehouseId() == main);
    }

    @Test
    void 비활성_품목_공급처_창고는_건너뜀() throws Exception {
        patchJson(mvc, owner.token(), "/api/items/" + syrup, Map.of("active", false), 200);
        patchJson(mvc, owner.token(), "/api/warehouses/" + second, Map.of("active", false), 200);
        assertThat(autoReorderService.draftFor(owner.storeId())).hasSize(1);
        assertThat(autoLines()).extracting(AutoLine::itemId).containsExactly(bean);

        patchJson(mvc, owner.token(), "/api/items/" + syrup, Map.of("active", true), 200);
        patchJson(mvc, owner.token(), "/api/suppliers/" + supplierB, Map.of("active", false), 200);
        assertThat(autoReorderService.draftFor(owner.storeId())).isEmpty();
    }

    @Test
    void 두번_실행해도_두번째는_빈_목록() {
        assertThat(autoReorderService.draftFor(owner.storeId())).hasSize(3);
        assertThat(autoReorderService.draftFor(owner.storeId())).isEmpty();
        assertThat(autoLines()).hasSize(3);
    }

    @Test
    void 자동발주를_취소하면_다음_실행에_다시_생성() throws Exception {
        List<Long> ids = autoReorderService.draftFor(owner.storeId());
        for (Long id : ids) {
            postJson(mvc, owner.token(), "/api/purchase-orders/" + id + "/cancel", Map.of(), 200);
        }
        assertThat(autoLines()).noneMatch(AutoLine::autoOpen);
        assertThat(autoReorderService.draftFor(owner.storeId())).hasSize(3);
    }

    @Test
    void 마감하면_다시_생성() throws Exception {
        autoReorderService.draftFor(owner.storeId());
        AutoLine syrupLine = autoLines().stream().filter(l -> l.itemId() == syrup).findFirst().orElseThrow();
        long poId = syrupLine.poId();
        long lineId = jdbc.queryForObject("select id from purchase_order_line where po_id = ?", Long.class, poId);
        postJson(mvc, owner.token(), "/api/purchase-orders/" + poId + "/confirm", Map.of(), 200);
        postWithKey(mvc, owner.token(), "/api/purchase-orders/" + poId + "/receipts",
                Map.of("lines", List.of(Map.of("lineId", lineId, "qty", "1"))), newKey(), 201); // 시럽 1 < 안전 2
        postJson(mvc, owner.token(), "/api/purchase-orders/" + poId + "/close", Map.of(), 200);

        List<Long> again = autoReorderService.draftFor(owner.storeId());
        assertThat(again).hasSize(1);
        assertThat(autoLines()).filteredOn(l -> l.itemId() == syrup).hasSize(2)
                .filteredOn(AutoLine::autoOpen).extracting(AutoLine::poId).containsExactly(again.get(0));
    }

    @Test
    void 완납되면_다시_생성되지만_재고가_차면_안생김() throws Exception {
        autoReorderService.draftFor(owner.storeId());
        AutoLine syrupLine = autoLines().stream().filter(l -> l.itemId() == syrup).findFirst().orElseThrow();
        long lineId = jdbc.queryForObject("select id from purchase_order_line where po_id = ?", Long.class,
                syrupLine.poId());
        postJson(mvc, owner.token(), "/api/purchase-orders/" + syrupLine.poId() + "/confirm", Map.of(), 200);
        postWithKey(mvc, owner.token(), "/api/purchase-orders/" + syrupLine.poId() + "/receipts",
                Map.of("lines", List.of(Map.of("lineId", lineId, "qty", "3.5"))), newKey(), 201);
        assertThat(autoLines()).filteredOn(l -> l.itemId() == syrup).noneMatch(AutoLine::autoOpen);
        assertThat(autoReorderService.draftFor(owner.storeId())).isEmpty(); // 시럽 3.5 ≥ 안전 2
    }

    @Test
    void 동시_2회_실행해도_자동줄_중복없음() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<List<Long>>> futures = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                return autoReorderService.draftFor(owner.storeId());
            }));
        }
        start.countDown();
        int failures = 0;
        for (Future<List<Long>> f : futures) {
            try {
                f.get();
            } catch (ExecutionException e) {
                failures++;
            }
        }
        pool.shutdown();
        assertThat(failures).isLessThanOrEqualTo(1);
        Integer duplicates = jdbc.queryForObject("""
                select count(*) from (select pol.item_id, pol.warehouse_id from purchase_order_line pol
                  join purchase_order po on po.id = pol.po_id
                  where po.store_id = ? and po.auto_generated group by 1, 2 having count(*) > 1) d
                """, Integer.class, owner.storeId());
        assertThat(duplicates).isZero();
        assertThat(autoLines()).hasSize(3);
    }

    @Test
    void 다른_매장_데이터는_건드리지_않음() throws Exception {
        Owner other = signup(mvc);
        long s = createSupplier(mvc, other.token(), "남의 공급처");
        long w = createWarehouse(mvc, other.token(), "남의 창고");
        long i = createItem(mvc, other.token(), "X", "남의 품목");
        policy(other, i, w, s, "5", "5");

        autoReorderService.draftFor(owner.storeId());
        assertThat(jdbc.queryForObject("select count(*) from purchase_order where store_id = ?", Integer.class,
                other.storeId())).isZero();
        assertThat(autoReorderService.draftFor(other.storeId())).hasSize(1);
    }

    @Test
    void API는_로그인_매장만_staff는_403() throws Exception {
        Owner other = signup(mvc);
        String staff = createMember(mvc, owner.token(), "STAFF");
        postJson(mvc, staff, "/api/purchase-orders/auto-draft", Map.of(), 403);

        JsonNode res = postJson(mvc, owner.token(), "/api/purchase-orders/auto-draft", Map.of(), 200);
        assertThat(res.get("purchaseOrderIds")).hasSize(3);
        JsonNode list = getJson(mvc, owner.token(), "/api/purchase-orders?autoGenerated=true", 200);
        assertThat(list.get("totalElements").asLong()).isEqualTo(3);

        String manager = createMember(mvc, owner.token(), "MANAGER");
        assertThat(postJson(mvc, manager, "/api/purchase-orders/auto-draft", Map.of(), 200)
                .get("purchaseOrderIds")).isEmpty();
        assertThat(postJson(mvc, other.token(), "/api/purchase-orders/auto-draft", Map.of(), 200)
                .get("purchaseOrderIds")).isEmpty();
    }

    @Test
    void 자동_발주는_묶음_배수로_올리고_묶음을_복사한다() throws Exception {
        patchJson(mvc, owner.token(), "/api/items/" + bean, Map.of("packName", "박스", "packSize", 24), 200);
        List<Long> ids = autoReorderService.draftFor(owner.storeId());

        Map<String, Object> l = jdbc.queryForMap("""
                select po_id, ordered_qty, pack_name, pack_size, unit_price from purchase_order_line
                where item_id = ? and warehouse_id = ?
                """, bean, main);
        assertThat((BigDecimal) l.get("ordered_qty")).isEqualByComparingTo("24"); // 정책 20 → 24
        assertThat(l.get("pack_name")).isEqualTo("박스");
        assertThat((BigDecimal) l.get("pack_size")).isEqualByComparingTo("24");
        assertThat(l.get("unit_price")).isNull();
        assertThat(autoLines()).anyMatch(x -> x.itemId() == syrup && x.qty().compareTo(new BigDecimal("3.5")) == 0);
        assertThat(jdbc.queryForObject("select reorder_qty from stock_policy where item_id = ? and warehouse_id = ?",
                BigDecimal.class, bean, main)).isEqualByComparingTo("20");
        assertThat(ids).contains((Long) l.get("po_id"));
        postJson(mvc, owner.token(), "/api/purchase-orders/" + l.get("po_id") + "/confirm", Map.of(), 200);
    }

    @Test
    void 이동중_수량이_있으면_미달로_보지_않음() throws Exception {
        // 2호점 원두: 안전 4, 현재 1 → 본점에서 5를 보내 오는 중이면(1 + 5 ≥ 4) 발주하지 않는다
        postWithKey(mvc, owner.token(), "/api/returns",
                Map.of("itemId", bean, "warehouseId", main, "qty", "10", "memo", "보충"), newKey(), 201);
        long transferId = postWithKey(mvc, owner.token(), "/api/transfers", Map.of("fromWarehouseId", main,
                "toWarehouseId", second, "lines", List.of(Map.of("itemId", bean, "qty", "5"))), newKey(), 201)
                .get("id").asLong();
        postWithKey(mvc, owner.token(), "/api/transfers/" + transferId + "/ship", Map.of(), newKey(), 200);

        autoReorderService.draftFor(owner.storeId());
        assertThat(autoLines()).noneMatch(l -> l.itemId() == bean && l.warehouseId() == second)
                .anyMatch(l -> l.itemId() == bean && l.warehouseId() == main); // 본점은 13 − 5 = 8 < 10
    }
}
