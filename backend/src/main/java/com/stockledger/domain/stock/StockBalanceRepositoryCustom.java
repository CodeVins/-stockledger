package com.stockledger.domain.stock;

import com.stockledger.domain.stock.dto.StockRow;
import com.stockledger.domain.stock.dto.StockSearchCondition;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface StockBalanceRepositoryCustom {

    Page<StockRow> search(Long storeId, StockSearchCondition cond, Pageable pageable);
}
