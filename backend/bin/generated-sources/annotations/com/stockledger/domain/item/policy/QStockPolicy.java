package com.stockledger.domain.item.policy;

import static com.querydsl.core.types.PathMetadataFactory.*;

import com.querydsl.core.types.dsl.*;

import com.querydsl.core.types.PathMetadata;
import javax.annotation.processing.Generated;
import com.querydsl.core.types.Path;


/**
 * QStockPolicy is a Querydsl query type for StockPolicy
 */
@Generated("com.querydsl.codegen.DefaultEntitySerializer")
public class QStockPolicy extends EntityPathBase<StockPolicy> {

    private static final long serialVersionUID = -359900423L;

    public static final QStockPolicy stockPolicy = new QStockPolicy("stockPolicy");

    public final com.stockledger.global.common.QBaseTimeEntity _super = new com.stockledger.global.common.QBaseTimeEntity(this);

    //inherited
    public final DateTimePath<java.time.Instant> createdAt = _super.createdAt;

    public final NumberPath<Long> itemId = createNumber("itemId", Long.class);

    public final NumberPath<java.math.BigDecimal> reorderQty = createNumber("reorderQty", java.math.BigDecimal.class);

    public final NumberPath<java.math.BigDecimal> safetyStock = createNumber("safetyStock", java.math.BigDecimal.class);

    public final NumberPath<Long> supplierId = createNumber("supplierId", Long.class);

    //inherited
    public final DateTimePath<java.time.Instant> updatedAt = _super.updatedAt;

    public final NumberPath<Long> warehouseId = createNumber("warehouseId", Long.class);

    public QStockPolicy(String variable) {
        super(StockPolicy.class, forVariable(variable));
    }

    public QStockPolicy(Path<? extends StockPolicy> path) {
        super(path.getType(), path.getMetadata());
    }

    public QStockPolicy(PathMetadata metadata) {
        super(StockPolicy.class, metadata);
    }

}

