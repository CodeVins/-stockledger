package com.stockledger.domain.item;

import com.stockledger.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 품목. SKU는 매장 안에서 유니크하고 등록 후 바꿀 수 없다(원장·발주가 참조). */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Item extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long storeId;

    @Column(nullable = false, length = 50, updatable = false)
    private String sku;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 20)
    private String unit;

    @Column(length = 50)
    private String category;

    @Column(nullable = false)
    private boolean active = true;

    public Item(Long storeId, String sku, String name, String unit, String category) {
        this.storeId = storeId;
        this.sku = sku;
        this.name = name;
        this.unit = unit;
        this.category = category;
    }

    /** null인 값은 그대로 둔다. */
    public void update(String name, String unit, String category, Boolean active) {
        if (name != null) {
            this.name = name;
        }
        if (unit != null) {
            this.unit = unit;
        }
        if (category != null) {
            this.category = category;
        }
        if (active != null) {
            this.active = active;
        }
    }
}
