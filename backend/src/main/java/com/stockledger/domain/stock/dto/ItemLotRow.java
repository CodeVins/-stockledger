package com.stockledger.domain.stock.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 여러 품목의 남은 로트 한 줄(실사 화면). status는 LotRow와 같다. */
public record ItemLotRow(Long itemId, Long lotId, LocalDate expiresOn, BigDecimal onHand, String status) {
}
