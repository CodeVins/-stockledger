package com.stockledger.domain.transfer.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 줄 상한은 요청(100품목)이 날짜로 나뉜 뒤에도 남게 넉넉히: 넘으면 출발한 물건을 받을 방법이 없다.
 * 도착 확정. 모든 줄을(날짜별로 실렸으면 날짜마다) 정확히 한 번씩. 0 ≤ 받은 ≤ 보낸, 모자란 만큼은 이동 손실로 기록.
 */
public record TransferReceiveRequest(@NotEmpty @Size(max = 10_000) @Valid List<TransferReceiveLineRequest> lines,
                                     @Size(max = 200) String memo) {
}
