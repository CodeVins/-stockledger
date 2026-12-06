package com.stockledger.domain.auth.dto;

import com.stockledger.global.validation.BcryptLength;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SignupRequest(
        @NotBlank @Size(max = 50) String storeName,
        @NotBlank @Size(max = 30) String ownerName,
        @NotBlank @Email @Size(max = 100) String email,
        @NotBlank @Size(min = 8, max = 64) @BcryptLength String password) {

    /** 검증 전에 이메일 앞뒤 공백을 지워 " a@b.com" 같은 입력이 @Email에 걸리지 않게 한다. */
    public SignupRequest {
        email = email == null ? null : email.trim();
    }
}
