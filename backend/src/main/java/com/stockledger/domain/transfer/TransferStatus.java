package com.stockledger.domain.transfer;

/** 이동 상태. REQUESTED → SHIPPED → RECEIVED, REQUESTED만 CANCELED로 취소. */
public enum TransferStatus {
    REQUESTED, SHIPPED, RECEIVED, CANCELED
}
