package com.stockledger.domain.member.dto;

import com.stockledger.domain.member.Role;

public record MeResponse(Long id, String name, String email, Role role, Long storeId, String storeName) {
}
