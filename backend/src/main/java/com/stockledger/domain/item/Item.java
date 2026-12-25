package com.stockledger.domain.item;

import com.stockledger.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.math.BigDecimal;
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

    /** 매장 안에서 유니크(NULL은 여러 개 가능). 검색은 정확히 같을 때만. */
    @Column(length = 50)
    private String barcode;

    @Column(nullable = false)
    private boolean active = true;

    /** 유통기한 관리 품목이면 재고를 (창고, 유통기한) 로트로 나눠 기록한다. 재고가 0일 때만 바꿀 수 있다. */
    @Column(nullable = false)
    private boolean lotTracked;

    /** 묶음 이름·크기는 함께만 있다(없으면 둘 다 null). 재고 수량은 묶음과 상관없이 unit 단위. */
    @Column(length = 20)
    private String packName;

    @Column(precision = 12, scale = 3)
    private BigDecimal packSize;

    public Item(Long storeId, String sku, String name, String unit, String category, String barcode) {
        this.storeId = storeId;
        this.sku = sku;
        this.name = name;
        this.unit = unit;
        this.category = category;
        this.barcode = barcode;
    }

    public Item(Long storeId, String sku, String name, String unit, String category, String barcode,
                boolean lotTracked) {
        this(storeId, sku, name, unit, category, barcode);
        this.lotTracked = lotTracked;
    }

    /** 묶음이 없으면 null. */
    public Pack getPack() {
        return Pack.of(packName, packSize);
    }

    /** null이면 묶음을 지운다. */
    public void changePack(Pack pack) {
        this.packName = pack == null ? null : pack.name();
        this.packSize = pack == null ? null : pack.size();
    }

    public void changeLotTracked(boolean lotTracked) {
        this.lotTracked = lotTracked;
    }

    /** null인 값은 그대로 둔다. 분류·바코드는 빈 문자열이면 지운다. */
    public void update(String name, String unit, String category, String barcode, Boolean active) {
        if (barcode != null) {
            this.barcode = barcode.isBlank() ? null : barcode.trim();
        }
        if (name != null) {
            this.name = name;
        }
        if (unit != null) {
            this.unit = unit;
        }
        if (category != null) {
            this.category = category.isBlank() ? null : category.trim();
        }
        if (active != null) {
            this.active = active;
        }
    }
}
