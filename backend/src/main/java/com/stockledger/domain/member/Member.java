package com.stockledger.domain.member;

import com.stockledger.global.common.BaseTimeEntity;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.util.Locale;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Member extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long storeId;

    @Column(nullable = false, unique = true, length = 100)
    private String email;

    @Column(nullable = false, length = 100)
    private String passwordHash;

    @Column(nullable = false, length = 30)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Role role;

    @Column(nullable = false)
    private boolean active = true;

    public Member(Long storeId, String email, String passwordHash, String name, Role role) {
        this.storeId = storeId;
        this.email = normalizeEmail(email);
        this.passwordHash = passwordHash;
        this.name = name;
        this.role = role;
    }

    /** 이메일은 앞뒤 공백을 지우고 소문자로 저장·조회한다. */
    public static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    public boolean isOwner() {
        return role == Role.OWNER;
    }

    /** 매장당 OWNER는 1명: OWNER의 역할은 못 바꾸고, 누구도 OWNER로 바꿀 수 없다. */
    public void changeRole(Role newRole) {
        assertNotOwner();
        if (newRole == Role.OWNER) {
            throw new BusinessException(ErrorCode.INVALID_ROLE);
        }
        this.role = newRole;
    }

    public void deactivate() {
        assertNotOwner();
        this.active = false;
    }

    public void activate() {
        this.active = true;
    }

    public void changePassword(String encodedPassword) {
        this.passwordHash = encodedPassword;
    }

    private void assertNotOwner() {
        if (isOwner()) {
            throw new BusinessException(ErrorCode.CANNOT_MODIFY_OWNER);
        }
    }
}
