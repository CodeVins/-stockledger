package com.stockledger.domain.purchase;

import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createSupplier;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** DB 수준 방어선: 자동 발주 줄 중복 금지(부분 유니크), 수량 CHECK, 발주서 내 품목 중복 금지, Batch 메타 테이블. */
@IntegrationTest
class PurchaseSchemaTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    Owner owner;
    long itemId;
    long warehouseId;
    long supplierId;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        itemId = createItem(mvc, owner.token(), "SKU-1", "원두");
        warehouseId = createWarehouse(mvc, owner.token(), "창고");
        supplierId = createSupplier(mvc, owner.token(), "공급처");
    }

    private long insertPo(boolean auto) {
        return jdbc.queryForObject("""
                insert into purchase_order(store_id, supplier_id, warehouse_id, status, auto_generated)
                values (?, ?, ?, 'DRAFT', ?) returning id
                """, Long.class, owner.storeId(), supplierId, warehouseId, auto);
    }

    private void insertLine(long poId, String ordered, String received, boolean autoOpen) {
        jdbc.update("""
                insert into purchase_order_line(po_id, item_id, warehouse_id, ordered_qty, received_qty, auto_open)
                values (?, ?, ?, ?::numeric, ?::numeric, ?)
                """, poId, itemId, warehouseId, ordered, received, autoOpen);
    }

    @Test
    void 자동_진행중_줄은_품목창고당_하나() {
        insertLine(insertPo(true), "5", "0", true);
        assertThatThrownBy(() -> insertLine(insertPo(true), "5", "0", true))
                .isInstanceOf(DataAccessException.class);
        // 진행 중이 아닌(auto_open=false) 줄은 몇 개든 허용
        insertLine(insertPo(true), "5", "0", false);
        insertLine(insertPo(false), "5", "0", false);
    }

    @Test
    void 입고는_주문을_넘을_수_없다() {
        long po = insertPo(false);
        assertThatThrownBy(() -> insertLine(po, "5", "6", false)).isInstanceOf(DataAccessException.class);
    }

    @Test
    void 반품은_입고를_넘을_수_없다() {
        long po = insertPo(false);
        assertThatThrownBy(() -> jdbc.update("""
                insert into purchase_order_line(po_id, item_id, warehouse_id, ordered_qty, received_qty, returned_qty)
                values (?, ?, ?, 5, 2, 3)
                """, po, itemId, warehouseId)).isInstanceOf(DataAccessException.class);
    }

    @Test
    void 같은_발주서_같은_품목_중복_불가() {
        long po = insertPo(false);
        insertLine(po, "5", "0", false);
        assertThatThrownBy(() -> insertLine(po, "3", "0", false)).isInstanceOf(DataAccessException.class);
    }

    @Test
    void 발주서_상태는_정해진_값만() {
        assertThatThrownBy(() -> jdbc.update("""
                insert into purchase_order(store_id, supplier_id, warehouse_id, status, auto_generated)
                values (?, ?, ?, 'SHIPPED', false)
                """, owner.storeId(), supplierId, warehouseId)).isInstanceOf(DataAccessException.class);
    }

    @Test
    void BATCH_메타_테이블이_있다() {
        Integer count = jdbc.queryForObject(
                "select count(*) from information_schema.tables where table_name = 'batch_job_instance'",
                Integer.class);
        assertThat(count).isEqualTo(1);
    }
}
