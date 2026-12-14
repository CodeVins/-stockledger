package com.stockledger.domain.stock;

import com.stockledger.domain.stock.dto.LedgerRow;
import com.stockledger.domain.stock.dto.LedgerSearchCondition;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface StockLedgerRepositoryCustom {

    /** 호출 전에 itemId가 로그인 매장 소속인지 검증해야 한다. */
    /** itemId가 null이면 매장 전체. */
    Page<LedgerRow> search(Long storeId, Long itemId, LedgerSearchCondition cond, Pageable pageable);
}
