package com.stockledger.domain.stock;

import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** DB 수준 방어선: 원장 append-only, 잔액 음수 금지, 정정·초기재고 중복 금지. */
@IntegrationTest
class StockSchemaTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    Owner owner;
    long itemId;
    long warehouseId;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        itemId = createItem(mvc, owner.token(), "SKU-1", "원두");
        warehouseId = createWarehouse(mvc, owner.token(), "창고");
    }

    private long insertLedger(String type, String reason, String qty, Long reversalOf) {
        return jdbc.queryForObject("""
                insert into stock_ledger(store_id, item_id, warehouse_id, type, reason, qty, reversal_of,
                                         occurred_at, created_by)
                values (?, ?, ?, ?, ?, ?::numeric, ?, now(), ?) returning id
                """, Long.class, owner.storeId(), itemId, warehouseId, type, reason, qty, reversalOf,
                owner.memberId());
    }

    @Test
    void 원장은_UPDATE_불가() {
        long id = insertLedger("ISSUE", "SALE", "-1", null);
        assertThatThrownBy(() -> jdbc.update("update stock_ledger set qty = -2 where id = ?", id))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("stock_ledger is append-only");
    }

    @Test
    void 원장은_DELETE_불가() {
        long id = insertLedger("ISSUE", "SALE", "-1", null);
        assertThatThrownBy(() -> jdbc.update("delete from stock_ledger where id = ?", id))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("stock_ledger is append-only");
    }

    @Test
    void 잔액은_음수_불가() {
        assertThatThrownBy(() -> jdbc.update("""
                insert into stock_balance(item_id, warehouse_id, store_id, on_hand) values (?, ?, ?, -1)
                """, itemId, warehouseId, owner.storeId()))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void 같은_행을_두번_정정_불가() {
        long original = insertLedger("ISSUE", "SALE", "-1", null);
        insertLedger("ISSUE", "CORRECTION", "1", original);
        assertThatThrownBy(() -> insertLedger("ISSUE", "CORRECTION", "1", original))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void 초기재고_OPENING은_품목창고당_하나() {
        insertLedger("ADJUSTMENT", "OPENING", "5", null);
        assertThatThrownBy(() -> insertLedger("ADJUSTMENT", "OPENING", "5", null))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void 수량_0인_원장은_불가() {
        assertThatThrownBy(() -> insertLedger("ISSUE", "SALE", "0", null))
                .isInstanceOf(DataAccessException.class);
    }
}
