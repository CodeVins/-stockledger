package com.stockledger.domain.stock;

import java.math.BigDecimal;

/**
 * 잔액 한 행에 더할 증감: 실재고(on_hand), 할당(allocated), 이동중(in_transit). 부호 포함.
 * 가용 = 실재고 − 할당이므로 가용 변화는 onHand − allocated.
 */
public record BalanceDelta(BigDecimal onHand, BigDecimal allocated, BigDecimal inTransit) {

    public static BalanceDelta onHand(BigDecimal qty) {
        return new BalanceDelta(qty, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    public static BalanceDelta allocated(BigDecimal qty) {
        return new BalanceDelta(BigDecimal.ZERO, qty, BigDecimal.ZERO);
    }

    public static BalanceDelta inTransit(BigDecimal qty) {
        return new BalanceDelta(BigDecimal.ZERO, BigDecimal.ZERO, qty);
    }

    public BigDecimal availableChange() {
        return onHand.subtract(allocated);
    }
}
