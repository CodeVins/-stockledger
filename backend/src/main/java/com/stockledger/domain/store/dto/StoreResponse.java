package com.stockledger.domain.store.dto;

import com.stockledger.domain.store.Store;

/** 로그인 매장 정보(발주서 인쇄의 "보내는 곳"). */
public record StoreResponse(String name, String representative, String businessNo, String address, String phone) {

    public static StoreResponse from(Store s) {
        return new StoreResponse(s.getName(), s.getRepresentative(), s.getBusinessNo(), s.getAddress(), s.getPhone());
    }
}
