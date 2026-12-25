package com.stockledger.domain.transfer.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 도착 확정. 모든 줄을(날짜별로 실렸으면 날짜마다) 정확히 한 번씩. 0 ≤ 받은 ≤ 보낸, 모자란 만큼은 이동 손실로 기록. */
public record TransferReceiveRequest(@NotEmpty @Size(max = 500) @Valid List<TransferReceiveLineRequest> lines,
                                     @Size(max = 200) String memo) {
}
