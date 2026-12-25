package com.stockledger.domain.stock;

import com.stockledger.domain.stock.dto.CategoryCount;
import com.stockledger.domain.stock.dto.ExpiringLotRow;
import com.stockledger.domain.stock.dto.ItemLotRow;
import com.stockledger.domain.stock.dto.LedgerRow;
import com.stockledger.domain.stock.dto.LotRow;
import com.stockledger.domain.stock.dto.LedgerSearchCondition;
import com.stockledger.domain.stock.dto.StockRow;
import com.stockledger.domain.stock.dto.StockSearchCondition;
import com.stockledger.global.common.PageResponse;
import com.stockledger.global.security.LoginMember;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class StockQueryController {

    private final StockQueryService queryService;
    private final LotQueryService lotQueryService;

    /** 현재고 목록. 분류(category·uncategorized)로 거르고 sort(기본 NAME)로 정렬. */
    @GetMapping("/stocks")
    public PageResponse<StockRow> stocks(@AuthenticationPrincipal LoginMember me,
                                         @ParameterObject StockSearchCondition cond,
                                         @ParameterObject Pageable pageable) {
        return queryService.stocks(me.storeId(), cond, PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
    }

    /** 현재고 분류 칩: /stocks와 같은 조건(창고·미달·검색어)에서 분류별 건수. category·uncategorized·sort는 무시. */
    @GetMapping("/stocks/categories")
    public List<CategoryCount> categories(@AuthenticationPrincipal LoginMember me,
                                          @ParameterObject StockSearchCondition cond) {
        return queryService.categoryCounts(me.storeId(), cond);
    }

    /** 내가 이 창고에서 최근 처리한 품목(출고·폐기·반품 화면의 바로가기). */
    @GetMapping("/stocks/recent-items")
    public List<StockRow> recentItems(@AuthenticationPrincipal LoginMember me, @RequestParam Long warehouseId) {
        return queryService.recentItems(me.storeId(), me.memberId(), warehouseId);
    }

    /** 품목의 남은 로트(유통기한 관리 품목). */
    @GetMapping("/stocks/{itemId}/lots")
    public List<LotRow> lots(@AuthenticationPrincipal LoginMember me, @PathVariable Long itemId,
                             @RequestParam Long warehouseId) {
        return lotQueryService.lots(me.storeId(), itemId, warehouseId);
    }

    /** 여러 품목(1~100개)의 남은 로트. 실사 화면이 현재고 한 쪽을 요청 한 번으로 채운다. */
    @GetMapping("/lots")
    public List<ItemLotRow> itemLots(@AuthenticationPrincipal LoginMember me, @RequestParam Long warehouseId,
                                     @RequestParam List<Long> itemIds) {
        return lotQueryService.lots(me.storeId(), warehouseId, itemIds);
    }

    /** 지났거나 곧 지나는 로트. 창고를 빼면 매장 전체. */
    @GetMapping("/lots/expiring")
    public List<ExpiringLotRow> expiring(@AuthenticationPrincipal LoginMember me,
                                         @RequestParam(required = false) Long warehouseId) {
        return lotQueryService.expiring(me.storeId(), warehouseId);
    }

    /** 품목 원장 이력. 최신순 고정, 기본 50건. */
    @GetMapping("/stocks/{itemId}/ledger")
    public PageResponse<LedgerRow> ledger(@AuthenticationPrincipal LoginMember me, @PathVariable Long itemId,
                                          @ParameterObject LedgerSearchCondition cond,
                                          @ParameterObject @PageableDefault(size = 50) Pageable pageable) {
        return queryService.ledger(me.storeId(), itemId, cond,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
    }

    /** 매장 전체 최근 처리 내역. 처리자 조회는 사장 기능이라 OWNER·MANAGER. 최신순, 기본 50건. */
    @GetMapping("/ledger")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public PageResponse<LedgerRow> storeLedger(@AuthenticationPrincipal LoginMember me,
                                               @ParameterObject LedgerSearchCondition cond,
                                               @ParameterObject @PageableDefault(size = 50) Pageable pageable) {
        return queryService.storeLedger(me.storeId(), cond,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
    }
}
