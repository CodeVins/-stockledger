package com.stockledger.domain.report;

import com.stockledger.domain.purchase.PurchaseOrderService;
import java.time.YearMonth;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 월 마감: 매장의 그달 말 실재고를 스냅샷으로 남긴다(배치 monthlyCloseJob이 매월 1일 호출). */
@Service
@RequiredArgsConstructor
public class MonthlyCloseService {

    private final MonthlyStockQuery query;

    /** 끝난 달만 마감한다. 스냅샷은 덮어쓰지 않으므로 진행 중인 달을 저장하면 다음 달 기초가 계속 틀린다. */
    @Transactional
    public int close(Long storeId, YearMonth month) {
        if (!month.isBefore(YearMonth.now(PurchaseOrderService.KST))) {
            throw new IllegalArgumentException("끝나지 않은 달은 마감할 수 없습니다: " + month);
        }
        return query.closeMonth(storeId, month);
    }
}
