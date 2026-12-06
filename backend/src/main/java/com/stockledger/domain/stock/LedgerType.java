package com.stockledger.domain.stock;

/** 원장 변동 유형. 부호는 업무가 정한다(PLANNING.md 2절 표). */
public enum LedgerType {
    RECEIPT, ISSUE, RETURN_IN, RETURN_OUT, DISPOSAL, TRANSFER_OUT, TRANSFER_IN, ADJUSTMENT
}
