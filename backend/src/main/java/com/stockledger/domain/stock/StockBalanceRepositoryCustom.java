package com.stockledger.domain.stock;

import com.stockledger.domain.stock.dto.CategoryCount;
import com.stockledger.domain.stock.dto.StockRow;
import java.util.List;
import com.stockledger.domain.stock.dto.StockSearchCondition;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface StockBalanceRepositoryCustom {

    Page<StockRow> search(Long storeId, StockSearchCondition cond, Pageable pageable);

    /** search와 같은 조건(분류·정렬 제외)에서 분류별 행 수. 분류 이름순, null 맨 뒤. */
    List<CategoryCount> categoryCounts(Long storeId, StockSearchCondition cond);
}
