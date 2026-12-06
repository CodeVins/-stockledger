package com.stockledger.domain.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import org.junit.jupiter.api.Test;

class MemberTest {

    private Member member(Role role) {
        return new Member(1L, "a@b.com", "hash", "이름", role);
    }

    @Test
    void owner는_역할을_바꿀_수_없다() {
        assertThatThrownBy(() -> member(Role.OWNER).changeRole(Role.STAFF))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.CANNOT_MODIFY_OWNER);
    }

    @Test
    void owner는_비활성화할_수_없다() {
        assertThatThrownBy(() -> member(Role.OWNER).deactivate())
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.CANNOT_MODIFY_OWNER);
    }

    @Test
    void 직원을_owner로_바꿀_수_없다() {
        assertThatThrownBy(() -> member(Role.STAFF).changeRole(Role.OWNER))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_ROLE);
    }

    @Test
    void 직원_역할_변경과_비활성화_재활성화() {
        Member m = member(Role.STAFF);
        m.changeRole(Role.MANAGER);
        m.deactivate();
        assertThat(m.getRole()).isEqualTo(Role.MANAGER);
        assertThat(m.isActive()).isFalse();
        m.activate();
        assertThat(m.isActive()).isTrue();
    }
}
