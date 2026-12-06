package com.stockledger.domain.member.dto;

import com.stockledger.domain.member.Member;
import com.stockledger.domain.member.Role;

public record MemberResponse(Long id, String name, String email, Role role, boolean active) {

    public static MemberResponse from(Member m) {
        return new MemberResponse(m.getId(), m.getName(), m.getEmail(), m.getRole(), m.isActive());
    }
}
