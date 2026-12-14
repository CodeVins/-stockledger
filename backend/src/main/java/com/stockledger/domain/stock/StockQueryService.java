package com.stockledger.domain.stock;

import com.stockledger.domain.item.ItemService;
import com.stockledger.domain.stock.dto.LedgerRow;
import com.stockledger.domain.stock.dto.LedgerSearchCondition;
import com.stockledger.domain.stock.dto.StockRow;
import com.stockledger.domain.stock.dto.StockSearchCondition;
import com.stockledger.global.common.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StockQueryService {

    private final StockBalanceRepository balanceRepository;
    private final StockLedgerRepository ledgerRepository;
    private final ItemService itemService;

    public PageResponse<StockRow> stocks(Long storeId, StockSearchCondition cond, Pageable pageable) {
        return PageResponse.from(balanceRepository.search(storeId, cond, pageable));
    }

    public PageResponse<LedgerRow> ledger(Long storeId, Long itemId, LedgerSearchCondition cond, Pageable pageable) {
        itemService.get(storeId, itemId);
        return PageResponse.from(ledgerRepository.search(storeId, itemId, cond, pageable));
    }

    /** 매장 전체 원장(최근 처리 내역). */
    public PageResponse<LedgerRow> storeLedger(Long storeId, LedgerSearchCondition cond, Pageable pageable) {
        return PageResponse.from(ledgerRepository.search(storeId, null, cond, pageable));
    }
}
