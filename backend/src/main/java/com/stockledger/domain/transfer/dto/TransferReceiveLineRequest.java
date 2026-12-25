package com.stockledger.domain.transfer.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 줄별 받은 수량. 0이면 전량 손실. 유통기한 관리 품목은 실린 날짜마다 한 줄(expiresOn 필수). */
public record TransferReceiveLineRequest(
        @NotNull Long lineId,
        @NotNull @DecimalMin("0") @Digits(integer = 9, fraction = 3) BigDecimal receivedQty,
        LocalDate expiresOn) {
}
