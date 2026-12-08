package com.stockledger.domain.purchase;

import com.stockledger.domain.purchase.dto.AutoDraftResponse;
import com.stockledger.domain.purchase.dto.PurchaseOrderCreateRequest;
import com.stockledger.domain.purchase.dto.PurchaseOrderDetail;
import com.stockledger.domain.purchase.dto.PurchaseOrderLinesRequest;
import com.stockledger.domain.purchase.dto.PurchaseOrderSearchCondition;
import com.stockledger.domain.purchase.dto.PurchaseOrderSummary;
import com.stockledger.domain.purchase.dto.ReceiptRequest;
import com.stockledger.domain.purchase.dto.ReceiptResponse;
import com.stockledger.domain.purchase.dto.SupplierReturnRequest;
import com.stockledger.domain.stock.dto.MovementResponse;
import com.stockledger.global.common.PageResponse;
import com.stockledger.global.security.LoginMember;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 발주서. 작성·줄수정·확정·취소·마감은 OWNER·MANAGER, 조회는 전체. */
@RestController
@RequestMapping("/api/purchase-orders")
@RequiredArgsConstructor
public class PurchaseOrderController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final PurchaseOrderService purchaseOrderService;
    private final PurchaseReceivingService receivingService;
    private final AutoReorderService autoReorderService;

    /** 최신순 고정(Pageable의 sort는 무시), 기본 20건. */
    @GetMapping
    public PageResponse<PurchaseOrderSummary> search(@AuthenticationPrincipal LoginMember me,
                                                     @ParameterObject PurchaseOrderSearchCondition cond,
                                                     @ParameterObject Pageable pageable) {
        return purchaseOrderService.search(me.storeId(), cond,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
    }

    @GetMapping("/{id}")
    public PurchaseOrderDetail detail(@AuthenticationPrincipal LoginMember me, @PathVariable Long id) {
        return purchaseOrderService.detail(me.storeId(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public PurchaseOrderDetail create(@AuthenticationPrincipal LoginMember me,
                                      @Valid @RequestBody PurchaseOrderCreateRequest req) {
        return purchaseOrderService.create(me.storeId(), me.memberId(), req);
    }

    @PutMapping("/{id}/lines")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public PurchaseOrderDetail replaceLines(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
                                            @Valid @RequestBody PurchaseOrderLinesRequest req) {
        return purchaseOrderService.replaceLines(me.storeId(), id, req);
    }

    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public PurchaseOrderDetail confirm(@AuthenticationPrincipal LoginMember me, @PathVariable Long id) {
        return purchaseOrderService.confirm(me.storeId(), id);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public PurchaseOrderDetail cancel(@AuthenticationPrincipal LoginMember me, @PathVariable Long id) {
        return purchaseOrderService.cancel(me.storeId(), id);
    }

    @PostMapping("/{id}/close")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public PurchaseOrderDetail close(@AuthenticationPrincipal LoginMember me, @PathVariable Long id) {
        return purchaseOrderService.close(me.storeId(), id);
    }

    /** 입고 확정. 전체 권한, Idempotency-Key 필수. */
    @PostMapping("/{id}/receipts")
    @ResponseStatus(HttpStatus.CREATED)
    public ReceiptResponse receive(@AuthenticationPrincipal LoginMember me,
                                   @RequestHeader(value = IDEMPOTENCY_KEY, required = false) String key,
                                   @PathVariable Long id, @Valid @RequestBody ReceiptRequest req) {
        return receivingService.receive(me, key, id, req);
    }

    /** 공급처 반품. 전체 권한, Idempotency-Key 필수. */
    @PostMapping("/{id}/returns")
    @ResponseStatus(HttpStatus.CREATED)
    public MovementResponse returnToSupplier(@AuthenticationPrincipal LoginMember me,
                                             @RequestHeader(value = IDEMPOTENCY_KEY, required = false) String key,
                                             @PathVariable Long id, @Valid @RequestBody SupplierReturnRequest req) {
        return receivingService.returnToSupplier(me, key, id, req);
    }

    /** 로그인 매장만 대상으로 자동 발주 로직을 즉시 실행(배치 Job을 거치지 않음). 시연·테스트용. */
    @PostMapping("/auto-draft")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public AutoDraftResponse autoDraft(@AuthenticationPrincipal LoginMember me) {
        return new AutoDraftResponse(autoReorderService.draftFor(me.storeId()));
    }
}
