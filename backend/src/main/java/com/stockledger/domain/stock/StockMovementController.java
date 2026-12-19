package com.stockledger.domain.stock;

import com.stockledger.domain.stock.dto.BatchMovementResponse;
import com.stockledger.domain.stock.dto.DisposalBatchRequest;
import com.stockledger.domain.stock.dto.DisposalRequest;
import com.stockledger.domain.stock.dto.IssueBatchRequest;
import com.stockledger.domain.stock.dto.IssueRequest;
import com.stockledger.domain.stock.dto.MovementResponse;
import com.stockledger.domain.stock.dto.OpeningRequest;
import com.stockledger.domain.stock.dto.ReturnBatchRequest;
import com.stockledger.domain.stock.dto.ReturnRequest;
import com.stockledger.domain.stock.dto.ReverseRequest;
import org.springframework.web.bind.annotation.PathVariable;
import com.stockledger.global.security.LoginMember;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 재고를 바꾸는 업무 API. 모두 Idempotency-Key 헤더 필수(없으면 400 IDEMPOTENCY_KEY_REQUIRED). */
@RestController
@RequiredArgsConstructor
public class StockMovementController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final StockMovementService movementService;

    @PostMapping("/api/stocks/opening")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public MovementResponse opening(@AuthenticationPrincipal LoginMember me,
                                    @RequestHeader(value = IDEMPOTENCY_KEY, required = false) String key,
                                    @Valid @RequestBody OpeningRequest req) {
        return movementService.opening(me, key, req);
    }

    @PostMapping("/api/issues")
    @ResponseStatus(HttpStatus.CREATED)
    public MovementResponse issue(@AuthenticationPrincipal LoginMember me,
                                  @RequestHeader(value = IDEMPOTENCY_KEY, required = false) String key,
                                  @Valid @RequestBody IssueRequest req) {
        return movementService.issue(me, key, req);
    }

    @PostMapping("/api/returns")
    @ResponseStatus(HttpStatus.CREATED)
    public MovementResponse returnIn(@AuthenticationPrincipal LoginMember me,
                                     @RequestHeader(value = IDEMPOTENCY_KEY, required = false) String key,
                                     @Valid @RequestBody ReturnRequest req) {
        return movementService.returnIn(me, key, req);
    }

    @PostMapping("/api/ledger/{id}/reverse")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public MovementResponse reverse(@AuthenticationPrincipal LoginMember me,
                                    @RequestHeader(value = IDEMPOTENCY_KEY, required = false) String key,
                                    @PathVariable Long id, @Valid @RequestBody(required = false) ReverseRequest req) {
        return movementService.reverse(me, key, id, req == null ? new ReverseRequest(null) : req);
    }

    @PostMapping("/api/issues/batch")
    @ResponseStatus(HttpStatus.CREATED)
    public BatchMovementResponse issueBatch(@AuthenticationPrincipal LoginMember me,
                                            @RequestHeader(value = IDEMPOTENCY_KEY, required = false) String key,
                                            @Valid @RequestBody IssueBatchRequest req) {
        return movementService.issueBatch(me, key, req);
    }

    @PostMapping("/api/disposals/batch")
    @ResponseStatus(HttpStatus.CREATED)
    public BatchMovementResponse disposeBatch(@AuthenticationPrincipal LoginMember me,
                                              @RequestHeader(value = IDEMPOTENCY_KEY, required = false) String key,
                                              @Valid @RequestBody DisposalBatchRequest req) {
        return movementService.disposeBatch(me, key, req);
    }

    @PostMapping("/api/returns/batch")
    @ResponseStatus(HttpStatus.CREATED)
    public BatchMovementResponse returnBatch(@AuthenticationPrincipal LoginMember me,
                                             @RequestHeader(value = IDEMPOTENCY_KEY, required = false) String key,
                                             @Valid @RequestBody ReturnBatchRequest req) {
        return movementService.returnBatch(me, key, req);
    }

    @PostMapping("/api/disposals")
    @ResponseStatus(HttpStatus.CREATED)
    public MovementResponse dispose(@AuthenticationPrincipal LoginMember me,
                                    @RequestHeader(value = IDEMPOTENCY_KEY, required = false) String key,
                                    @Valid @RequestBody DisposalRequest req) {
        return movementService.dispose(me, key, req);
    }
}
