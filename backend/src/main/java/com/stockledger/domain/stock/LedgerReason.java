package com.stockledger.domain.stock;

/** 출고 목적(SALE/USAGE), 폐기 사유(EXPIRED/DAMAGED/OTHER), 초기재고(OPENING), 정정(CORRECTION). */
public enum LedgerReason {
    OPENING, SALE, USAGE, EXPIRED, DAMAGED, OTHER, CORRECTION
}
