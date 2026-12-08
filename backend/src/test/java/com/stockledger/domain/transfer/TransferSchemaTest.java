package com.stockledger.domain.transfer;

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

/** DB 수준 방어선: 같은 창고 이동 금지, 이동 내 품목 중복 금지, 받은 + 손실 = 보낸, TRANSIT_LOSS 사유. */
@IntegrationTest
class TransferSchemaTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    Owner owner;
    long itemId;
    long from;
    long to;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        itemId = createItem(mvc, owner.token(), "SKU-1", "원두");
        from = createWarehouse(mvc, owner.token(), "본점");
        to = createWarehouse(mvc, owner.token(), "1호점");
    }

    private long insertTransfer(long fromWh, long toWh) {
        return jdbc.queryForObject("""
                insert into transfer(store_id, from_warehouse_id, to_warehouse_id, status, requested_by, requested_at)
                values (?, ?, ?, 'REQUESTED', ?, now()) returning id
                """, Long.class, owner.storeId(), fromWh, toWh, owner.memberId());
    }

    private void insertLine(long transferId, String qty, String received, String lost) {
        jdbc.update("""
                insert into transfer_line(transfer_id, item_id, qty, received_qty, lost_qty)
                values (?, ?, ?::numeric, ?::numeric, ?::numeric)
                """, transferId, itemId, qty, received, lost);
    }

    @Test
    void 출발과_도착이_같으면_불가() {
        assertThatThrownBy(() -> insertTransfer(from, from)).isInstanceOf(DataAccessException.class);
    }

    @Test
    void 같은_이동_같은_품목_중복_불가() {
        long t = insertTransfer(from, to);
        insertLine(t, "5", null, null);
        assertThatThrownBy(() -> insertLine(t, "3", null, null)).isInstanceOf(DataAccessException.class);
    }

    @Test
    void 받은_수량과_손실의_합은_보낸_수량() {
        insertLine(insertTransfer(from, to), "5", "4", "1");
        assertThatThrownBy(() -> insertLine(insertTransfer(from, to), "5", "3", "1"))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> insertLine(insertTransfer(from, to), "5", "5", null))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void 원장에_TRANSIT_LOSS_사유를_쓸_수_있다() {
        jdbc.update("""
                insert into stock_ledger(store_id, item_id, warehouse_id, type, reason, qty, occurred_at, created_by)
                values (?, ?, ?, 'ADJUSTMENT', 'TRANSIT_LOSS', -1, now(), ?)
                """, owner.storeId(), itemId, to, owner.memberId());
    }

    @Test
    void 이동_상태는_정해진_값만() {
        assertThatThrownBy(() -> jdbc.update("""
                insert into transfer(store_id, from_warehouse_id, to_warehouse_id, status, requested_by, requested_at)
                values (?, ?, ?, 'LOST', ?, now())
                """, owner.storeId(), from, to, owner.memberId())).isInstanceOf(DataAccessException.class);
    }
}
