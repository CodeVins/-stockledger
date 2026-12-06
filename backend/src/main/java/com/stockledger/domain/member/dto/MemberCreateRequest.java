package com.stockledger.domain.member.dto;

import com.stockledger.global.validation.BcryptLength;
import com.stockledger.domain.member.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record MemberCreateRequest(
        @NotBlank @Size(max = 30) String name,
        @NotBlank @Email @Size(max = 100) String email,
        @NotBlank @Size(min = 8, max = 64) @BcryptLength String password,
        @NotNull Role role) {

    public MemberCreateRequest {
        email = email == null ? null : email.trim();
    }
}
