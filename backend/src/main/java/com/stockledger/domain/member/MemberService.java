package com.stockledger.domain.member;

import com.stockledger.domain.member.dto.MeResponse;
import com.stockledger.domain.member.dto.MemberCreateRequest;
import com.stockledger.domain.member.dto.MemberResponse;
import com.stockledger.domain.member.dto.MemberUpdateRequest;
import com.stockledger.domain.member.dto.PasswordChangeRequest;
import com.stockledger.domain.store.StoreRepository;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import com.stockledger.global.security.LoginMember;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MemberService {

    private final MemberRepository memberRepository;
    private final StoreRepository storeRepository;
    private final PasswordEncoder passwordEncoder;

    public MeResponse me(LoginMember login) {
        Member m = get(login.memberId(), login.storeId());
        String storeName = storeRepository.findById(login.storeId()).orElseThrow().getName();
        return new MeResponse(m.getId(), m.getName(), m.getEmail(), m.getRole(), m.getStoreId(), storeName);
    }

    public List<MemberResponse> list(Long storeId) {
        return memberRepository.findAllByStoreIdOrderByIdAsc(storeId).stream().map(MemberResponse::from).toList();
    }

    @Transactional
    public MemberResponse create(Long storeId, MemberCreateRequest req) {
        if (req.role() == Role.OWNER) {
            throw new BusinessException(ErrorCode.INVALID_ROLE);
        }
        String email = Member.normalizeEmail(req.email());
        if (memberRepository.existsByEmail(email)) {
            throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
        }
        Member saved = memberRepository.save(
                new Member(storeId, email, passwordEncoder.encode(req.password()), req.name(), req.role()));
        return MemberResponse.from(saved);
    }

    @Transactional
    public MemberResponse update(Long storeId, Long memberId, MemberUpdateRequest req) {
        Member m = get(memberId, storeId);
        if (req.role() != null) {
            m.changeRole(req.role());
        }
        if (Boolean.FALSE.equals(req.active())) {
            m.deactivate();
        } else if (Boolean.TRUE.equals(req.active())) {
            m.activate();
        }
        return MemberResponse.from(m);
    }

    @Transactional
    public void changePassword(LoginMember login, PasswordChangeRequest req) {
        Member m = get(login.memberId(), login.storeId());
        if (!passwordEncoder.matches(req.currentPassword(), m.getPasswordHash())) {
            throw new BusinessException(ErrorCode.WRONG_PASSWORD);
        }
        m.changePassword(passwordEncoder.encode(req.newPassword()));
    }

    private Member get(Long memberId, Long storeId) {
        return memberRepository.findByIdAndStoreId(memberId, storeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
    }
}
