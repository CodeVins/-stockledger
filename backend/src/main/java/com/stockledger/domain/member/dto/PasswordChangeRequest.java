package com.stockledger.domain.member.dto;

import com.stockledger.global.validation.BcryptLength;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordChangeRequest(@NotBlank String currentPassword, @NotBlank @Size(min = 8, max = 64) @BcryptLength String newPassword) {
}
