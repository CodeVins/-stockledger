package com.stockledger.domain.item.policy;

import com.stockledger.domain.item.policy.dto.StockPolicyRequest;
import com.stockledger.domain.item.policy.dto.StockPolicyResponse;
import com.stockledger.global.security.LoginMember;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/items/{itemId}/policies")
@RequiredArgsConstructor
public class StockPolicyController {

    private final StockPolicyService stockPolicyService;

    @GetMapping
    public List<StockPolicyResponse> list(@AuthenticationPrincipal LoginMember me, @PathVariable Long itemId) {
        return stockPolicyService.list(me.storeId(), itemId);
    }

    /** 생성과 갱신을 같은 요청으로 처리한다(upsert). */
    @PutMapping("/{warehouseId}")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public StockPolicyResponse upsert(@AuthenticationPrincipal LoginMember me, @PathVariable Long itemId,
                                      @PathVariable Long warehouseId, @Valid @RequestBody StockPolicyRequest req) {
        return stockPolicyService.upsert(me.storeId(), itemId, warehouseId, req);
    }
}
