package com.stockledger.domain.item.dto;

/** null·빈 값인 조건은 무시한다. keyword는 SKU·이름 부분일치(대소문자 무시), category는 정확일치. */
public record ItemSearchCondition(String keyword, String category, Boolean active) {
}
