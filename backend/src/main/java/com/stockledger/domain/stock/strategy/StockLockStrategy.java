package com.stockledger.domain.stock.strategy;

import com.stockledger.domain.stock.BalanceDelta;
import com.stockledger.domain.stock.BalanceSnapshot;

/**
 * 잔액 한 행에 실재고·할당·이동중 증감을 한 UPDATE로 더한다. 결과 가용
 * ((on_hand + dOnHand) − (allocated + dAllocated))이 음수가 되면 BusinessException(INSUFFICIENT_STOCK).
 * allocated·in_transit ≥ 0은 DB CHECK가 최후 방어선. 호출 전에 잔액 행이 존재해야 한다(StockService.ensureBalance).
 * stock_balance를 바꾸는 SQL은 이 인터페이스의 구현에만 있다.
 */
public interface StockLockStrategy {

    LockStrategyType type();

    BalanceSnapshot apply(Long itemId, Long warehouseId, BalanceDelta delta);
}
