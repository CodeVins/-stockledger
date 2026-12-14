package com.stockledger.domain.stock;

import static com.querydsl.core.types.PathMetadataFactory.*;

import com.querydsl.core.types.dsl.*;

import com.querydsl.core.types.PathMetadata;
import javax.annotation.processing.Generated;
import com.querydsl.core.types.Path;


/**
 * QStockBalance is a Querydsl query type for StockBalance
 */
@Generated("com.querydsl.codegen.DefaultEntitySerializer")
public class QStockBalance extends EntityPathBase<StockBalance> {

    private static final long serialVersionUID = -1060602772L;

    public static final QStockBalance stockBalance = new QStockBalance("stockBalance");

    public final NumberPath<java.math.BigDecimal> allocated = createNumber("allocated", java.math.BigDecimal.class);

    public final NumberPath<java.math.BigDecimal> inTransit = createNumber("inTransit", java.math.BigDecimal.class);

    public final NumberPath<Long> itemId = createNumber("itemId", Long.class);

    public final NumberPath<java.math.BigDecimal> onHand = createNumber("onHand", java.math.BigDecimal.class);

    public final NumberPath<Long> storeId = createNumber("storeId", Long.class);

    public final DateTimePath<java.time.Instant> updatedAt = createDateTime("updatedAt", java.time.Instant.class);

    public final NumberPath<Long> version = createNumber("version", Long.class);

    public final NumberPath<Long> warehouseId = createNumber("warehouseId", Long.class);

    public QStockBalance(String variable) {
        super(StockBalance.class, forVariable(variable));
    }

    public QStockBalance(Path<? extends StockBalance> path) {
        super(path.getType(), path.getMetadata());
    }

    public QStockBalance(PathMetadata metadata) {
        super(StockBalance.class, metadata);
    }

}

