package com.stockledger.domain.store;

import com.stockledger.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 매장 = 테넌트. 모든 기준정보·재고 데이터는 store_id로 구분된다. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Store extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String name;

    // 발주서 인쇄의 "보내는 곳". 모두 선택 입력
    @Column(length = 30)
    private String representative;

    @Column(length = 20)
    private String businessNo;

    @Column(length = 200)
    private String address;

    @Column(length = 30)
    private String phone;

    public Store(String name) {
        this.name = name;
    }

    /** null = 변경 없음, 공백뿐 = 지우기(이름은 요청 검증이 막음), 그 외 trim. */
    public void update(String name, String representative, String businessNo, String address, String phone) {
        if (name != null) this.name = name.trim();
        if (representative != null) this.representative = blankToNull(representative);
        if (businessNo != null) this.businessNo = blankToNull(businessNo);
        if (address != null) this.address = blankToNull(address);
        if (phone != null) this.phone = blankToNull(phone);
    }

    public static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
