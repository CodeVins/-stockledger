package com.stockledger.domain.purchase.suggest;

import com.stockledger.global.security.LoginMember;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ReorderSuggestionController {

    private final ReorderSuggestionService suggestionService;

    /** 권장 발주 수량. itemIds는 쉼표로(1~100개), 결과는 요청 순서. supplierId가 없으면 정책 공급처의 리드타임. */
    @GetMapping("/api/purchase-orders/suggestions")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public List<ReorderSuggestion> suggest(@AuthenticationPrincipal LoginMember me, @RequestParam Long warehouseId,
                                           @RequestParam(required = false) Long supplierId,
                                           @RequestParam List<Long> itemIds) {
        return suggestionService.suggest(me.storeId(), warehouseId, supplierId, itemIds, Instant.now());
    }
}
