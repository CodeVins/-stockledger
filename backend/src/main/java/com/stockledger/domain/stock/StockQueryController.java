package com.stockledger.domain.stock;

import com.stockledger.domain.stock.dto.LedgerRow;
import com.stockledger.domain.stock.dto.LedgerSearchCondition;
import com.stockledger.domain.stock.dto.StockRow;
import com.stockledger.domain.stock.dto.StockSearchCondition;
import com.stockledger.global.common.PageResponse;
import com.stockledger.global.security.LoginMember;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/stocks")
@RequiredArgsConstructor
public class StockQueryController {

    private final StockQueryService queryService;

    /** 현재고 목록. 정렬은 SKU, 창고명 고정. */
    @GetMapping
    public PageResponse<StockRow> stocks(@AuthenticationPrincipal LoginMember me,
                                         @ParameterObject StockSearchCondition cond,
                                         @ParameterObject Pageable pageable) {
        return queryService.stocks(me.storeId(), cond, PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
    }

    /** 품목 원장 이력. 최신순 고정, 기본 50건. */
    @GetMapping("/{itemId}/ledger")
    public PageResponse<LedgerRow> ledger(@AuthenticationPrincipal LoginMember me, @PathVariable Long itemId,
                                          @ParameterObject LedgerSearchCondition cond,
                                          @ParameterObject @PageableDefault(size = 50) Pageable pageable) {
        return queryService.ledger(me.storeId(), itemId, cond,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
    }
}
