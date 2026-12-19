package com.stockledger.domain.stock.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 품목의 남은 로트. status: EXPIRED(오늘 이전)·SOON(오늘~3일 뒤)·OK. */
public record LotRow(Long lotId, LocalDate expiresOn, BigDecimal onHand, String status) {
}
