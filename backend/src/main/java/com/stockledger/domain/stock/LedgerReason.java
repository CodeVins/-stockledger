package com.stockledger.domain.stock;

/** 출고 목적(SALE/USAGE), 폐기 사유(EXPIRED/DAMAGED/OTHER), 초기재고(OPENING), 정정(CORRECTION), 이동 손실(TRANSIT_LOSS), 실사(COUNT). */
public enum LedgerReason {
    OPENING, SALE, USAGE, EXPIRED, DAMAGED, OTHER, CORRECTION, TRANSIT_LOSS, COUNT
}
