package com.stockledger.domain.stock.strategy;

import com.stockledger.domain.stock.BalanceSnapshot;
import java.math.BigDecimal;

/**
 * 잔액 한 행에 delta를 더한다. 결과 가용(on_hand − allocated)이 음수가 되면
 * BusinessException(INSUFFICIENT_STOCK). 호출 전에 잔액 행이 존재해야 한다(StockService.ensureBalance).
 * stock_balance를 바꾸는 SQL은 이 인터페이스의 구현에만 있다.
 */
public interface StockLockStrategy {

    LockStrategyType type();

    BalanceSnapshot apply(Long itemId, Long warehouseId, BigDecimal delta);
}
