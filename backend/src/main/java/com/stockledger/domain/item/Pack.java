package com.stockledger.domain.item;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** 묶음(1박스 = 24개). size는 묶음 하나에 든 낱개 수량. */
public record Pack(String name, BigDecimal size) {

    /** 저장된 두 칸에서 만든다. 묶음이 없으면 null. */
    public static Pack of(String name, BigDecimal size) {
        return size == null ? null : new Pack(name, size);
    }

    /** 낱개 수량을 묶음 배수로 올린다. */
    public BigDecimal ceil(BigDecimal qty) {
        return qty.divide(size, 0, RoundingMode.CEILING).multiply(size);
    }

    /** 낱개 수량이 묶음으로 딱 나누어떨어지는지. */
    public boolean fits(BigDecimal qty) {
        return qty.remainder(size).signum() == 0;
    }

    public boolean sameSize(BigDecimal other) {
        return other != null && size.compareTo(other) == 0;
    }
}
