package com.stockledger.domain.stock;

import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockledger.domain.stock.strategy.LockStrategyType;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import com.stockledger.support.TestFixtures.Owner;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** 같은 테스트를 세 가지 락 전략으로 실행한다. 하위 클래스가 stock.lock-strategy를 지정. */
abstract class StockServiceTestBase {

    @Autowired MockMvc mvc;
    @Autowired StockService stockService;
    @Autowired StockCommandExecutor executor;
    @Autowired JdbcTemplate jdbc;

    Owner owner;
    long itemId;
    long warehouseId;

    abstract LockStrategyType expectedStrategy();

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        itemId = createItem(mvc, owner.token(), "SKU-1", "원두");
        warehouseId = createWarehouse(mvc, owner.token(), "창고");
    }

    AppliedChange change(String delta) {
        BigDecimal d = new BigDecimal(delta);
        LedgerType type = d.signum() > 0 ? LedgerType.RETURN_IN : LedgerType.ISSUE;
        LedgerReason reason = d.signum() > 0 ? null : LedgerReason.SALE;
        return executor.execute(() -> stockService.apply(new StockChange(owner.storeId(), itemId, warehouseId,
                type, reason, d, null, owner.memberId(), "테스트")));
    }

    BigDecimal onHand() {
        return jdbc.queryForObject("select on_hand from stock_balance where item_id = ? and warehouse_id = ?",
                BigDecimal.class, itemId, warehouseId);
    }

    int ledgerRows() {
        return jdbc.queryForObject("select count(*) from stock_ledger where item_id = ?", Integer.class, itemId);
    }

    @Test
    void 설정한_전략이_선택된다() {
        assertThat(stockService.strategyType()).isEqualTo(expectedStrategy());
    }

    @Test
    void 증가하면_잔액_행이_생기고_원장_1행() {
        AppliedChange applied = change("5");
        assertThat(applied.balance().onHand()).isEqualByComparingTo("5");
        assertThat(applied.ledger().getQty()).isEqualByComparingTo("5");
        assertThat(applied.ledger().getCreatedBy()).isEqualTo(owner.memberId());
        assertThat(onHand()).isEqualByComparingTo("5");
        assertThat(ledgerRows()).isEqualTo(1);
    }

    @Test
    void 가용보다_많이_차감하면_INSUFFICIENT_STOCK_그리고_변화없음() {
        change("5");
        assertThatThrownBy(() -> change("-6"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INSUFFICIENT_STOCK);
        assertThat(onHand()).isEqualByComparingTo("5");
        assertThat(ledgerRows()).isEqualTo(1);
    }

    @Test
    void 재고_행이_없는데_차감하면_INSUFFICIENT_STOCK() {
        assertThatThrownBy(() -> change("-1"))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INSUFFICIENT_STOCK);
        assertThat(ledgerRows()).isZero();
    }

    @Test
    void 정확히_가용만큼_차감하면_0() {
        change("5");
        assertThat(change("-5").balance().onHand()).isEqualByComparingTo("0");
    }

    @Test
    void 소수_수량() {
        change("2.5");
        assertThat(change("-0.75").balance().onHand()).isEqualByComparingTo("1.750");
    }
}
