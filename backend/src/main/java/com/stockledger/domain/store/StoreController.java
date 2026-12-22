package com.stockledger.domain.store;

import com.stockledger.domain.store.dto.StoreResponse;
import com.stockledger.domain.store.dto.StoreUpdateRequest;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import com.stockledger.global.security.LoginMember;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 로그인 매장 정보. 조회는 전체, 수정은 OWNER. */
@RestController
@RequestMapping("/api/store")
@RequiredArgsConstructor
public class StoreController {

    private final StoreRepository storeRepository;

    @GetMapping
    @Transactional(readOnly = true)
    public StoreResponse get(@AuthenticationPrincipal LoginMember me) {
        return StoreResponse.from(load(me));
    }

    @PatchMapping
    @Transactional
    @PreAuthorize("hasRole('OWNER')")
    public StoreResponse update(@AuthenticationPrincipal LoginMember me, @Valid @RequestBody StoreUpdateRequest req) {
        Store store = load(me);
        store.update(req.name(), req.representative(), req.businessNo(), req.address(), req.phone());
        return StoreResponse.from(store);
    }

    private Store load(LoginMember me) {
        return storeRepository.findById(me.storeId()).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }
}
