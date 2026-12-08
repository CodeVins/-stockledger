package com.stockledger.domain.transfer;

import com.stockledger.domain.transfer.dto.TransferCreateRequest;
import com.stockledger.domain.transfer.dto.TransferDetail;
import com.stockledger.domain.transfer.dto.TransferReceiveRequest;
import com.stockledger.domain.transfer.dto.TransferSearchCondition;
import com.stockledger.domain.transfer.dto.TransferSummary;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 재고 이동. 요청·출발·도착은 전체, 취소는 OWNER·MANAGER. 재고를 바꾸는 POST는 Idempotency-Key 필수. */
@RestController
@RequestMapping("/api/transfers")
@RequiredArgsConstructor
public class TransferController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final TransferService transferService;

    /** 최신순 고정(Pageable의 sort는 무시), 기본 20건. */
    @GetMapping
    public PageResponse<TransferSummary> search(@AuthenticationPrincipal LoginMember me,
                                                @ParameterObject TransferSearchCondition cond,
                                                @ParameterObject Pageable pageable) {
        return transferService.search(me.storeId(), cond,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
    }

    @GetMapping("/{id}")
    public TransferDetail detail(@AuthenticationPrincipal LoginMember me, @PathVariable Long id) {
        return transferService.detail(me.storeId(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TransferDetail request(@AuthenticationPrincipal LoginMember me,
                                  @RequestHeader(value = IDEMPOTENCY_KEY, required = false) String key,
                                  @Valid @RequestBody TransferCreateRequest req) {
        return transferService.request(me, key, req);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public TransferDetail cancel(@AuthenticationPrincipal LoginMember me,
                                 @RequestHeader(value = IDEMPOTENCY_KEY, required = false) String key,
                                 @PathVariable Long id) {
        return transferService.cancel(me, key, id);
    }

    @PostMapping("/{id}/ship")
    public TransferDetail ship(@AuthenticationPrincipal LoginMember me,
                               @RequestHeader(value = IDEMPOTENCY_KEY, required = false) String key,
                               @PathVariable Long id) {
        return transferService.ship(me, key, id);
    }

    @PostMapping("/{id}/receive")
    public TransferDetail receive(@AuthenticationPrincipal LoginMember me,
                                  @RequestHeader(value = IDEMPOTENCY_KEY, required = false) String key,
                                  @PathVariable Long id, @Valid @RequestBody TransferReceiveRequest req) {
        return transferService.receive(me, key, id, req);
    }
}
