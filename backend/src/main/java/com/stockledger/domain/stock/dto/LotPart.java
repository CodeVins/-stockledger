package com.stockledger.domain.stock.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 변경 한 건이 로트 하나에 남긴 몫. qty는 부호 포함. */
public record LotPart(Long lotId, LocalDate expiresOn, BigDecimal qty) {
}
