package com.stockledger.domain.auth.dto;

public record LoginResponse(String accessToken, long expiresIn) {
}
