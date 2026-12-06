package com.stockledger.domain.stock.dto;

import jakarta.validation.constraints.Size;

/** 정정 사유 메모(선택). */
public record ReverseRequest(@Size(max = 200) String memo) {
}
