package com.stockledger.domain.member;

import com.stockledger.domain.member.dto.MeResponse;
import com.stockledger.domain.member.dto.MemberCreateRequest;
import com.stockledger.domain.member.dto.MemberResponse;
import com.stockledger.domain.member.dto.MemberUpdateRequest;
import com.stockledger.domain.member.dto.PasswordChangeRequest;
import com.stockledger.global.security.LoginMember;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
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
@RequestMapping("/api/members")
@RequiredArgsConstructor
public class MemberController {

    private final MemberService memberService;

    @GetMapping("/me")
    public MeResponse me(@AuthenticationPrincipal LoginMember me) {
        return memberService.me(me);
    }

    @PatchMapping("/me/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@AuthenticationPrincipal LoginMember me, @Valid @RequestBody PasswordChangeRequest req) {
        memberService.changePassword(me, req);
    }

    @GetMapping
    @PreAuthorize("hasRole('OWNER')")
    public List<MemberResponse> list(@AuthenticationPrincipal LoginMember me) {
        return memberService.list(me.storeId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('OWNER')")
    public MemberResponse create(@AuthenticationPrincipal LoginMember me, @Valid @RequestBody MemberCreateRequest req) {
        return memberService.create(me.storeId(), req);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('OWNER')")
    public MemberResponse update(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
                                 @RequestBody MemberUpdateRequest req) {
        return memberService.update(me.storeId(), id, req);
    }
}
