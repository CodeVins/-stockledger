package com.stockledger.domain.stock;

import com.stockledger.domain.stock.dto.DisposalRequest;
import com.stockledger.domain.stock.dto.IssueRequest;
import com.stockledger.domain.stock.dto.MovementResponse;
import com.stockledger.domain.stock.dto.OpeningRequest;
import com.stockledger.domain.stock.dto.ReturnRequest;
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

    @PostMapping("/api/disposals")
    @ResponseStatus(HttpStatus.CREATED)
    public MovementResponse dispose(@AuthenticationPrincipal LoginMember me,
                                    @RequestHeader(value = IDEMPOTENCY_KEY, required = false) String key,
                                    @Valid @RequestBody DisposalRequest req) {
        return movementService.dispose(me, key, req);
    }
}
