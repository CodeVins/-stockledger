package com.stockledger.domain.item;

import com.stockledger.domain.item.dto.ItemCreateRequest;
import com.stockledger.domain.item.dto.ItemResponse;
import com.stockledger.domain.item.dto.ItemSearchCondition;
import com.stockledger.domain.item.dto.ItemUpdateRequest;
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
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/items")
@RequiredArgsConstructor
public class ItemController {

    private final ItemService itemService;

    /** 정렬은 id 오름차순 고정(Pageable의 sort는 무시). size 최대 100. */
    @GetMapping
    public PageResponse<ItemResponse> search(@AuthenticationPrincipal LoginMember me,
                                             @ParameterObject ItemSearchCondition cond,
                                             @ParameterObject Pageable pageable) {
        return itemService.search(me.storeId(), cond,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
    }

    @GetMapping("/{id}")
    public ItemResponse find(@AuthenticationPrincipal LoginMember me, @PathVariable Long id) {
        return itemService.find(me.storeId(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public ItemResponse create(@AuthenticationPrincipal LoginMember me, @Valid @RequestBody ItemCreateRequest req) {
        return itemService.create(me.storeId(), req);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public ItemResponse update(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
                               @Valid @RequestBody ItemUpdateRequest req) {
        return itemService.update(me.storeId(), id, req);
    }
}
