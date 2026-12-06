package com.stockledger.domain.member.dto;

import com.stockledger.domain.member.Role;

/** null인 필드는 바꾸지 않는다. */
public record MemberUpdateRequest(Role role, Boolean active) {
}
