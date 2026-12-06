package com.stockledger.domain.auth;

import com.stockledger.domain.auth.dto.LoginRequest;
import com.stockledger.domain.auth.dto.LoginResponse;
import com.stockledger.domain.auth.dto.SignupRequest;
import com.stockledger.domain.auth.dto.SignupResponse;
import com.stockledger.domain.member.Member;
import com.stockledger.domain.member.MemberRepository;
import com.stockledger.domain.member.Role;
import com.stockledger.domain.store.Store;
import com.stockledger.domain.store.StoreRepository;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import com.stockledger.global.security.JwtProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final StoreRepository storeRepository;
    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtProvider jwtProvider;

    /** 매장과 OWNER 계정을 한 트랜잭션에서 만든다. */
    @Transactional
    public SignupResponse signup(SignupRequest req) {
        String email = Member.normalizeEmail(req.email());
        if (memberRepository.existsByEmail(email)) {
            throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
        }
        Store store = storeRepository.save(new Store(req.storeName()));
        Member owner = memberRepository.save(
                new Member(store.getId(), email, passwordEncoder.encode(req.password()), req.ownerName(), Role.OWNER));
        return new SignupResponse(store.getId(), owner.getId());
    }

    /** 없는 계정·비밀번호 오류·비활성 계정 모두 같은 응답(계정 존재 여부를 드러내지 않음). */
    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest req) {
        Member member = memberRepository.findByEmail(Member.normalizeEmail(req.email()))
                .filter(Member::isActive)
                .filter(m -> passwordEncoder.matches(req.password(), m.getPasswordHash()))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));
        return new LoginResponse(jwtProvider.createToken(member), jwtProvider.expiresInSeconds());
    }
}
