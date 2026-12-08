package com.stockledger.domain.stock;

import java.math.BigDecimal;

/** 갱신 직후의 잔액. */
public record BalanceSnapshot(BigDecimal onHand, BigDecimal allocated, BigDecimal inTransit) {

    public BigDecimal available() {
        return onHand.subtract(allocated);
    }
}
