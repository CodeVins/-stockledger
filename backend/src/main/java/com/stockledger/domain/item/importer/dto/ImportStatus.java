package com.stockledger.domain.item.importer.dto;

/** NEW = 새로 등록, EXISTS = 같은 SKU가 이미 있어 건너뜀, ERROR = 고쳐야 할 줄. */
public enum ImportStatus {
    NEW, EXISTS, ERROR
}
