package com.stockledger.domain.stock;

import static com.querydsl.core.types.PathMetadataFactory.*;

import com.querydsl.core.types.dsl.*;

import com.querydsl.core.types.PathMetadata;
import javax.annotation.processing.Generated;
import com.querydsl.core.types.Path;


/**
 * QStockLedger is a Querydsl query type for StockLedger
 */
@Generated("com.querydsl.codegen.DefaultEntitySerializer")
public class QStockLedger extends EntityPathBase<StockLedger> {

    private static final long serialVersionUID = 1225371097L;

    public static final QStockLedger stockLedger = new QStockLedger("stockLedger");

    public final DateTimePath<java.time.Instant> createdAt = createDateTime("createdAt", java.time.Instant.class);

    public final NumberPath<Long> createdBy = createNumber("createdBy", Long.class);

    public final NumberPath<Long> id = createNumber("id", Long.class);

    public final NumberPath<Long> itemId = createNumber("itemId", Long.class);

    public final StringPath memo = createString("memo");

    public final DateTimePath<java.time.Instant> occurredAt = createDateTime("occurredAt", java.time.Instant.class);

    public final NumberPath<java.math.BigDecimal> qty = createNumber("qty", java.math.BigDecimal.class);

    public final EnumPath<LedgerReason> reason = createEnum("reason", LedgerReason.class);

    public final NumberPath<Long> refId = createNumber("refId", Long.class);

    public final StringPath refType = createString("refType");

    public final NumberPath<Long> reversalOf = createNumber("reversalOf", Long.class);

    public final NumberPath<Long> storeId = createNumber("storeId", Long.class);

    public final EnumPath<LedgerType> type = createEnum("type", LedgerType.class);

    public final NumberPath<Long> warehouseId = createNumber("warehouseId", Long.class);

    public QStockLedger(String variable) {
        super(StockLedger.class, forVariable(variable));
    }

    public QStockLedger(Path<? extends StockLedger> path) {
        super(path.getType(), path.getMetadata());
    }

    public QStockLedger(PathMetadata metadata) {
        super(StockLedger.class, metadata);
    }

}

