package com.stockledger.domain.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 이동 상태 전이와 도착 수량 규칙(엔티티 단위). */
class TransferTest {

    static final Instant T1 = Instant.parse("2026-12-08T01:00:00Z");
    static final Instant T2 = Instant.parse("2026-12-08T02:00:00Z");
    static final Instant T3 = Instant.parse("2026-12-08T03:00:00Z");

    /** 줄 2개(품목 101: 4, 품목 102: 2). 줄 id 1, 2. 요청자 9. */
    private Transfer requested() {
        Transfer t = Transfer.request(1L, 10L, 20L, 9L, T1, "메모");
        t.addLine(101L, new BigDecimal("4"));
        t.addLine(102L, new BigDecimal("2"));
        ReflectionTestUtils.setField(t.getLines().get(0), "id", 1L);
        ReflectionTestUtils.setField(t.getLines().get(1), "id", 2L);
        return t;
    }

    private Transfer shipped() {
        Transfer t = requested();
        t.ship(8L, T2);
        return t;
    }

    private static Map<Long, BigDecimal> received(String first, String second) {
        return Map.of(1L, new BigDecimal(first), 2L, new BigDecimal(second));
    }

    private static void assertError(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(code);
    }

    @Test
    void 요청하면_REQUESTED와_요청자_시각() {
        Transfer t = requested();
        assertThat(t.getStatus()).isEqualTo(TransferStatus.REQUESTED);
        assertThat(t.getRequestedBy()).isEqualTo(9L);
        assertThat(t.getRequestedAt()).isEqualTo(T1);
        assertThat(t.getLines()).allSatisfy(l -> assertThat(l.getReceivedQty()).isNull());
    }

    @Test
    void 같은_창고_요청은_SAME_WAREHOUSE_TRANSFER() {
        assertError(() -> Transfer.request(1L, 10L, 10L, 9L, T1, null), ErrorCode.SAME_WAREHOUSE_TRANSFER);
    }

    @Test
    void 출발과_도착과_취소의_처리자_시각() {
        Transfer t = shipped();
        assertThat(t.getStatus()).isEqualTo(TransferStatus.SHIPPED);
        assertThat(t.getShippedBy()).isEqualTo(8L);
        assertThat(t.getShippedAt()).isEqualTo(T2);
        t.receive(7L, T3, received("4", "2"));
        assertThat(t.getStatus()).isEqualTo(TransferStatus.RECEIVED);
        assertThat(t.getReceivedBy()).isEqualTo(7L);
        assertThat(t.getReceivedAt()).isEqualTo(T3);

        Transfer c = requested();
        c.cancel(6L, T2);
        assertThat(c.getStatus()).isEqualTo(TransferStatus.CANCELED);
        assertThat(c.getCanceledBy()).isEqualTo(6L);
        assertThat(c.getCanceledAt()).isEqualTo(T2);
    }

    @Test
    void 허용안된_전이는_INVALID_TRANSFER_STATUS() {
        assertError(() -> shipped().cancel(1L, T3), ErrorCode.INVALID_TRANSFER_STATUS);
        assertError(() -> shipped().ship(1L, T3), ErrorCode.INVALID_TRANSFER_STATUS);
        assertError(() -> requested().receive(1L, T3, received("4", "2")), ErrorCode.INVALID_TRANSFER_STATUS);
        Transfer done = shipped();
        done.receive(1L, T3, received("4", "2"));
        assertError(() -> done.ship(1L, T3), ErrorCode.INVALID_TRANSFER_STATUS);
        assertError(() -> done.cancel(1L, T3), ErrorCode.INVALID_TRANSFER_STATUS);
        assertError(() -> done.receive(1L, T3, received("4", "2")), ErrorCode.INVALID_TRANSFER_STATUS);
        Transfer canceled = requested();
        canceled.cancel(1L, T2);
        assertError(() -> canceled.ship(1L, T3), ErrorCode.INVALID_TRANSFER_STATUS);
    }

    @Test
    void 도착은_모든_줄을_한번씩() {
        assertError(() -> shipped().receive(1L, T3, Map.of(1L, new BigDecimal("4"))), ErrorCode.INVALID_INPUT);
        assertError(() -> shipped().receive(1L, T3, Map.of(1L, new BigDecimal("4"), 2L, BigDecimal.ONE,
                3L, BigDecimal.ONE)), ErrorCode.INVALID_INPUT);
        assertError(() -> shipped().receive(1L, T3, Map.of(1L, new BigDecimal("4"), 3L, BigDecimal.ONE)),
                ErrorCode.INVALID_INPUT);
    }

    @Test
    void 받은_수량_초과는_RECEIVED_EXCEEDS_SHIPPED() {
        Transfer t = shipped();
        assertError(() -> t.receive(1L, T3, received("4.001", "2")), ErrorCode.RECEIVED_EXCEEDS_SHIPPED);
        assertThat(t.getStatus()).isEqualTo(TransferStatus.SHIPPED);
        assertThat(t.getLines()).allSatisfy(l -> assertThat(l.getReceivedQty()).isNull());
    }

    @Test
    void 음수_받은_수량은_INVALID_INPUT() {
        assertError(() -> shipped().receive(1L, T3, received("-1", "2")), ErrorCode.INVALID_INPUT);
    }

    @Test
    void 일부_손실과_전량_손실() {
        Transfer t = shipped();
        t.receive(1L, T3, received("3", "0"));
        assertThat(t.getLines().get(0).getReceivedQty()).isEqualByComparingTo("3");
        assertThat(t.getLines().get(0).getLostQty()).isEqualByComparingTo("1");
        assertThat(t.getLines().get(1).getReceivedQty()).isEqualByComparingTo("0");
        assertThat(t.getLines().get(1).getLostQty()).isEqualByComparingTo("2");
        assertThat(t.hasLoss()).isTrue();
    }
}
