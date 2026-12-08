package com.stockledger.domain.report;

import java.time.YearMonth;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 월 마감: 매장의 그달 말 실재고를 스냅샷으로 남긴다(배치 monthlyCloseJob이 매월 1일 호출). */
@Service
@RequiredArgsConstructor
public class MonthlyCloseService {

    private final MonthlyStockQuery query;

    @Transactional
    public int close(Long storeId, YearMonth month) {
        return query.closeMonth(storeId, month);
    }
}
