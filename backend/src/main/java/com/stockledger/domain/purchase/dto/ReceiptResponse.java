package com.stockledger.domain.purchase.dto;

import com.stockledger.domain.purchase.PurchaseOrderStatus;
import java.math.BigDecimal;
import java.util.List;

/** 입고 결과. status는 입고 후 발주서 상태, remaining은 줄의 남은 주문 수량. */
public record ReceiptResponse(Long receiptId, Long poId, PurchaseOrderStatus status, List<Line> lines) {

    public record Line(Long lineId, BigDecimal qty, BigDecimal remaining, Long ledgerId) {
    }
}
