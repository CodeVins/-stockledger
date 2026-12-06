package com.stockledger.global.security;

import com.stockledger.domain.member.Role;

/** JWT에서 꺼낸 로그인 사용자. storeId는 오직 여기서만 가져온다. */
public record LoginMember(Long memberId, Long storeId, Role role) {
}
