package com.stockledger.domain.count;

import com.stockledger.domain.count.dto.CountLineRequest;
import com.stockledger.domain.count.dto.StockCountCreateRequest;
import com.stockledger.domain.count.dto.StockCountDetail;
import com.stockledger.domain.count.dto.StockCountSummary;
import com.stockledger.global.common.PageResponse;
import com.stockledger.global.security.LoginMember;
import jakarta.validation.Valid;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 재고 실사. 시작·줄 입력은 전체, 확정·취소는 OWNER·MANAGER. 확정은 Idempotency-Key 필수. */
@RestController
@RequestMapping("/api/stock-counts")
@RequiredArgsConstructor
public class StockCountController {

    private final StockCountService countService;

    /** 최신순, 기본 20건. */
    @GetMapping
    public PageResponse<StockCountSummary> search(@AuthenticationPrincipal LoginMember me,
                                                  @RequestParam(required = false) Long warehouseId,
                                                  @RequestParam(required = false) StockCountStatus status,
                                                  @ParameterObject Pageable pageable) {
        return countService.search(me.storeId(), warehouseId, status,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
    }

    @GetMapping("/{id}")
    public StockCountDetail detail(@AuthenticationPrincipal LoginMember me, @PathVariable Long id) {
        return countService.detail(me.storeId(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public StockCountDetail create(@AuthenticationPrincipal LoginMember me,
                                   @Valid @RequestBody StockCountCreateRequest req) {
        return countService.create(me, req);
    }

    @PutMapping("/{id}/lines/{itemId}")
    public StockCountDetail putLine(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
                                    @PathVariable Long itemId, @Valid @RequestBody CountLineRequest req) {
        return countService.putLine(me, id, itemId, req.expiresOn(), req.countedQty());
    }

    @DeleteMapping("/{id}/lines/{itemId}")
    public StockCountDetail deleteLine(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
                                       @PathVariable Long itemId,
                                       @RequestParam(required = false)
                                       @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiresOn) {
        return countService.deleteLine(me, id, itemId, expiresOn);
    }

    @PostMapping("/{id}/complete")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public StockCountDetail complete(@AuthenticationPrincipal LoginMember me,
                                     @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                     @PathVariable Long id) {
        return countService.complete(me, key, id);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public StockCountDetail cancel(@AuthenticationPrincipal LoginMember me, @PathVariable Long id) {
        return countService.cancel(me, id);
    }
}
