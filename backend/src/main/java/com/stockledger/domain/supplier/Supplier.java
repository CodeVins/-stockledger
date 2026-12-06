package com.stockledger.domain.supplier;

import com.stockledger.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Supplier extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long storeId;

    @Column(nullable = false, length = 50)
    private String name;

    /** 발주 후 입고까지 걸리는 일수. 3단계 권장 발주량 계산에 쓴다. */
    @Column(nullable = false)
    private int leadTimeDays;

    @Column(length = 100)
    private String contact;

    @Column(nullable = false)
    private boolean active = true;

    public Supplier(Long storeId, String name, int leadTimeDays, String contact) {
        this.storeId = storeId;
        this.name = name;
        this.leadTimeDays = leadTimeDays;
        this.contact = contact;
    }

    /** null인 값은 그대로 둔다. */
    public void update(String name, Integer leadTimeDays, String contact, Boolean active) {
        if (name != null) {
            this.name = name;
        }
        if (leadTimeDays != null) {
            this.leadTimeDays = leadTimeDays;
        }
        if (contact != null) {
            this.contact = contact;
        }
        if (active != null) {
            this.active = active;
        }
    }
}
