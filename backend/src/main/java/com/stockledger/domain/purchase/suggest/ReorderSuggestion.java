package com.stockledger.domain.purchase.suggest;

import java.math.BigDecimal;

/**
 * 권장 발주 수량과 근거. suggestedQty가 null이면 기간 안 사용 기록이 없음("사용 기록 부족").
 * 공식: 올림(dailyUsage × (leadTimeDays + 7) + safetyStock − (available + inTransit + onOrder)), 0 미만이면 0.
 */
public record ReorderSuggestion(Long itemId, BigDecimal dailyUsage, int days, int leadTimeDays,
                                BigDecimal safetyStock, BigDecimal available, BigDecimal inTransit,
                                BigDecimal onOrder, BigDecimal suggestedQty) {
}
