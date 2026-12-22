package com.stockledger.domain.store.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** null = 변경 없음, "" = 지우기(이름 제외). 형식 검사 없이 길이만. */
public record StoreUpdateRequest(
        @Size(min = 1, max = 50) @Pattern(regexp = ".*\\S.*", message = "공백만 입력할 수 없습니다") String name,
        @Size(max = 30) String representative,
        @Size(max = 20) String businessNo,
        @Size(max = 200) String address,
        @Size(max = 30) String phone) {
}
