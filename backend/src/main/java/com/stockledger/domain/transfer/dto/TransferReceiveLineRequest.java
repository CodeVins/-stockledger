package com.stockledger.domain.transfer.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/** 줄별 받은 수량. 0이면 전량 손실. */
public record TransferReceiveLineRequest(
        @NotNull Long lineId,
        @NotNull @DecimalMin("0") @Digits(integer = 9, fraction = 3) BigDecimal receivedQty) {
}
