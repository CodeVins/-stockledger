package com.stockledger.domain.stock;

/** 기록된 원장 행(원장 없는 변경이면 null)과 갱신 직후 잔액. */
public record AppliedChange(StockLedger ledger, BalanceSnapshot balance) {
}
