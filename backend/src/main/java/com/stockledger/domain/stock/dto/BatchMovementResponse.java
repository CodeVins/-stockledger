package com.stockledger.domain.stock.dto;

import java.util.List;

/** 일괄 처리 결과. 요청 줄 순서. */
public record BatchMovementResponse(List<MovementResponse> lines) {
}
