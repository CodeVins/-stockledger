package com.stockledger.domain.purchase;

import static com.stockledger.domain.purchase.PurchaseOrderStatus.CANCELED;
import static com.stockledger.domain.purchase.PurchaseOrderStatus.CLOSED;
import static com.stockledger.domain.purchase.PurchaseOrderStatus.DRAFT;
import static com.stockledger.domain.purchase.PurchaseOrderStatus.ORDERED;
import static com.stockledger.domain.purchase.PurchaseOrderStatus.PARTIALLY_RECEIVED;
import static com.stockledger.domain.purchase.PurchaseOrderStatus.RECEIVED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 발주서 상태 전이와 수량 규칙(엔티티 단위). */
class PurchaseOrderTest {

    static final Instant NOW = Instant.parse("2026-12-06T01:00:00Z");
    static final LocalDate EXPECTED = LocalDate.of(2026, 12, 8);

    /** 줄 2개(품목 1: 10, 품목 2: 5)짜리 발주서. 줄 id는 1, 2. */
    private PurchaseOrder po(boolean auto) {
        PurchaseOrder po = PurchaseOrder.draft(1L, 2L, 3L, auto, auto ? null : 9L, "메모");
        po.addLine(101L, new BigDecimal("10"), new BigDecimal("1500.00"));
        po.addLine(102L, new BigDecimal("5"), null);
        ReflectionTestUtils.setField(po.getLines().get(0), "id", 1L);
        ReflectionTestUtils.setField(po.getLines().get(1), "id", 2L);
        return po;
    }

    private PurchaseOrder ordered() {
        PurchaseOrder po = po(true);
        po.confirm(NOW, EXPECTED);
        return po;
    }

    private PurchaseOrder partiallyReceived() {
        PurchaseOrder po = ordered();
        po.receive(1L, new BigDecimal("4"));
        return po;
    }

    private PurchaseOrder received() {
        PurchaseOrder po = ordered();
        po.receive(1L, new BigDecimal("10"));
        po.receive(2L, new BigDecimal("5"));
        return po;
    }

    private static void assertError(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(code);
    }

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    @Test
    void 작성하면_DRAFT_줄은_자동여부와_창고를_따른다() {
        PurchaseOrder po = po(true);
        assertThat(po.getStatus()).isEqualTo(DRAFT);
        assertThat(po.getLines()).allSatisfy(l -> {
            assertThat(l.isAutoOpen()).isTrue();
            assertThat(l.getWarehouseId()).isEqualTo(3L);
            assertThat(l.getReceivedQty()).isEqualByComparingTo("0");
        });
        assertThat(po(false).getLines()).noneMatch(PurchaseOrderLine::isAutoOpen);
    }

    @Test
    void 확정하면_ORDERED와_발주일_예상입고일() {
        PurchaseOrder po = ordered();
        assertThat(po.getStatus()).isEqualTo(ORDERED);
        assertThat(po.getOrderedAt()).isEqualTo(NOW);
        assertThat(po.getExpectedAt()).isEqualTo(EXPECTED);
    }

    @Test
    void DRAFT는_줄_교체_가능_같은품목은_수정_없는품목은_삭제() {
        PurchaseOrder po = po(false);
        po.replaceLines(List.of(new PurchaseOrder.NewLine(101L, d("7"), null),
                new PurchaseOrder.NewLine(103L, d("1"), d("100"))));
        assertThat(po.getLines()).extracting(PurchaseOrderLine::getItemId).containsExactly(101L, 103L);
        assertThat(po.getLines().get(0).getOrderedQty()).isEqualByComparingTo("7");
    }

    @Test
    void 확정된_발주는_줄_수정_불가() {
        PurchaseOrder po = ordered();
        assertError(() -> po.replaceLines(List.of(new PurchaseOrder.NewLine(101L, d("1"), null))),
                ErrorCode.INVALID_PO_STATUS);
        assertError(() -> po.addLine(105L, d("1"), null), ErrorCode.INVALID_PO_STATUS);
    }

    @Test
    void 취소는_DRAFT와_ORDERED만() {
        PurchaseOrder draft = po(false);
        draft.cancel();
        assertThat(draft.getStatus()).isEqualTo(CANCELED);
        PurchaseOrder ordered = ordered();
        ordered.cancel();
        assertThat(ordered.getStatus()).isEqualTo(CANCELED);

        assertError(() -> partiallyReceived().cancel(), ErrorCode.INVALID_PO_STATUS);
        assertError(() -> received().cancel(), ErrorCode.INVALID_PO_STATUS);
        assertError(draft::cancel, ErrorCode.INVALID_PO_STATUS);
    }

    @Test
    void 마감은_PARTIALLY_RECEIVED만_잔량은_유지() {
        PurchaseOrder po = partiallyReceived();
        po.close(NOW);
        assertThat(po.getStatus()).isEqualTo(CLOSED);
        assertThat(po.getClosedAt()).isEqualTo(NOW);
        assertThat(po.getLines().get(0).remaining()).isEqualByComparingTo("6");

        assertError(() -> ordered().close(NOW), ErrorCode.INVALID_PO_STATUS);
        assertError(() -> po(false).close(NOW), ErrorCode.INVALID_PO_STATUS);
        assertError(() -> received().close(NOW), ErrorCode.INVALID_PO_STATUS);
    }

    @Test
    void 확정은_DRAFT만() {
        assertError(() -> ordered().confirm(NOW, EXPECTED), ErrorCode.INVALID_PO_STATUS);
    }

    @Test
    void DRAFT와_종료된_발주는_입고_불가() {
        assertError(() -> po(false).receive(1L, d("1")), ErrorCode.INVALID_PO_STATUS);
        assertError(() -> received().receive(1L, d("1")), ErrorCode.INVALID_PO_STATUS);
        PurchaseOrder closed = partiallyReceived();
        closed.close(NOW);
        assertError(() -> closed.receive(1L, d("1")), ErrorCode.INVALID_PO_STATUS);
    }

    @Test
    void 한번에_다_받으면_RECEIVED() {
        assertThat(received().getStatus()).isEqualTo(RECEIVED);
    }

    @Test
    void 마지막_줄만_덜_받으면_PARTIALLY_RECEIVED() {
        PurchaseOrder po = ordered();
        po.receive(1L, d("10"));
        po.receive(2L, d("4.5"));
        assertThat(po.getStatus()).isEqualTo(PARTIALLY_RECEIVED);
        assertThat(po.getLines().get(1).remaining()).isEqualByComparingTo("0.5");
        po.receive(2L, d("0.5"));
        assertThat(po.getStatus()).isEqualTo(RECEIVED);
    }

    @Test
    void 초과_입고_RECEIPT_EXCEEDS_ORDER() {
        PurchaseOrder po = partiallyReceived();
        assertError(() -> po.receive(1L, d("6.001")), ErrorCode.RECEIPT_EXCEEDS_ORDER);
        assertThat(po.getLines().get(0).getReceivedQty()).isEqualByComparingTo("4");
    }

    @Test
    void 없는_줄은_PO_LINE_NOT_FOUND() {
        assertError(() -> ordered().receive(99L, d("1")), ErrorCode.PO_LINE_NOT_FOUND);
        assertError(() -> received().returnToSupplier(99L, d("1")), ErrorCode.PO_LINE_NOT_FOUND);
    }

    @Test
    void 반품_누적_한도() {
        PurchaseOrder po = partiallyReceived(); // 줄 1 입고 4
        po.returnToSupplier(1L, d("3"));
        assertError(() -> po.returnToSupplier(1L, d("1.5")), ErrorCode.RETURN_EXCEEDS_RECEIVED);
        po.returnToSupplier(1L, d("1"));
        assertThat(po.getLines().get(0).getReturnedQty()).isEqualByComparingTo("4");
        assertThat(po.getStatus()).isEqualTo(PARTIALLY_RECEIVED);
    }

    @Test
    void 반품은_입고가_있는_상태만() {
        assertError(() -> ordered().returnToSupplier(1L, d("1")), ErrorCode.INVALID_PO_STATUS);
        assertError(() -> po(false).returnToSupplier(1L, d("1")), ErrorCode.INVALID_PO_STATUS);
        received().returnToSupplier(1L, d("1"));
        PurchaseOrder closed = partiallyReceived();
        closed.close(NOW);
        closed.returnToSupplier(1L, d("1"));
        assertThat(closed.getStatus()).isEqualTo(CLOSED);
    }

    @Test
    void 취소_마감_완납시_autoOpen_false() {
        PurchaseOrder canceled = ordered();
        canceled.cancel();
        PurchaseOrder closed = partiallyReceived();
        assertThat(closed.getLines()).allMatch(PurchaseOrderLine::isAutoOpen);
        closed.close(NOW);
        for (PurchaseOrder po : List.of(canceled, closed, received())) {
            assertThat(po.getLines()).noneMatch(PurchaseOrderLine::isAutoOpen);
        }
    }

    @Test
    void 진행중_상태_구분() {
        assertThat(List.of(PurchaseOrderStatus.values())).filteredOn(PurchaseOrderStatus::isOpen)
                .containsExactly(DRAFT, ORDERED, PARTIALLY_RECEIVED);
    }
}
