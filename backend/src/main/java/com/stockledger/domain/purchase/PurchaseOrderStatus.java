package com.stockledger.domain.purchase;

/**
 * 발주서 상태. DRAFT → ORDERED → PARTIALLY_RECEIVED → RECEIVED, 부분 입고는 CLOSED로 마감,
 * DRAFT·ORDERED는 CANCELED로 취소.
 */
public enum PurchaseOrderStatus {
    DRAFT, ORDERED, PARTIALLY_RECEIVED, RECEIVED, CLOSED, CANCELED;

    /** 진행 중(아직 물건이 더 들어올 수 있음). 자동 발주는 진행 중 발주가 있는 품목을 건너뛴다. */
    public boolean isOpen() {
        return this == DRAFT || this == ORDERED || this == PARTIALLY_RECEIVED;
    }
}
