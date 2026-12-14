package com.stockledger.domain.purchase;

import static com.querydsl.core.types.PathMetadataFactory.*;

import com.querydsl.core.types.dsl.*;

import com.querydsl.core.types.PathMetadata;
import javax.annotation.processing.Generated;
import com.querydsl.core.types.Path;
import com.querydsl.core.types.dsl.PathInits;


/**
 * QPurchaseOrderLine is a Querydsl query type for PurchaseOrderLine
 */
@Generated("com.querydsl.codegen.DefaultEntitySerializer")
public class QPurchaseOrderLine extends EntityPathBase<PurchaseOrderLine> {

    private static final long serialVersionUID = -214085598L;

    private static final PathInits INITS = PathInits.DIRECT2;

    public static final QPurchaseOrderLine purchaseOrderLine = new QPurchaseOrderLine("purchaseOrderLine");

    public final BooleanPath autoOpen = createBoolean("autoOpen");

    public final NumberPath<Long> id = createNumber("id", Long.class);

    public final NumberPath<Long> itemId = createNumber("itemId", Long.class);

    public final NumberPath<java.math.BigDecimal> orderedQty = createNumber("orderedQty", java.math.BigDecimal.class);

    public final QPurchaseOrder purchaseOrder;

    public final NumberPath<java.math.BigDecimal> receivedQty = createNumber("receivedQty", java.math.BigDecimal.class);

    public final NumberPath<java.math.BigDecimal> returnedQty = createNumber("returnedQty", java.math.BigDecimal.class);

    public final NumberPath<java.math.BigDecimal> unitPrice = createNumber("unitPrice", java.math.BigDecimal.class);

    public final NumberPath<Long> warehouseId = createNumber("warehouseId", Long.class);

    public QPurchaseOrderLine(String variable) {
        this(PurchaseOrderLine.class, forVariable(variable), INITS);
    }

    public QPurchaseOrderLine(Path<? extends PurchaseOrderLine> path) {
        this(path.getType(), path.getMetadata(), PathInits.getFor(path.getMetadata(), INITS));
    }

    public QPurchaseOrderLine(PathMetadata metadata) {
        this(metadata, PathInits.getFor(metadata, INITS));
    }

    public QPurchaseOrderLine(PathMetadata metadata, PathInits inits) {
        this(PurchaseOrderLine.class, metadata, inits);
    }

    public QPurchaseOrderLine(Class<? extends PurchaseOrderLine> type, PathMetadata metadata, PathInits inits) {
        super(type, metadata, inits);
        this.purchaseOrder = inits.isInitialized("purchaseOrder") ? new QPurchaseOrder(forProperty("purchaseOrder")) : null;
    }

}

