package com.stockledger.domain.count;

import static com.querydsl.core.types.PathMetadataFactory.*;

import com.querydsl.core.types.dsl.*;

import com.querydsl.core.types.PathMetadata;
import javax.annotation.processing.Generated;
import com.querydsl.core.types.Path;
import com.querydsl.core.types.dsl.PathInits;


/**
 * QStockCount is a Querydsl query type for StockCount
 */
@Generated("com.querydsl.codegen.DefaultEntitySerializer")
public class QStockCount extends EntityPathBase<StockCount> {

    private static final long serialVersionUID = 689529606L;

    public static final QStockCount stockCount = new QStockCount("stockCount");

    public final com.stockledger.global.common.QBaseTimeEntity _super = new com.stockledger.global.common.QBaseTimeEntity(this);

    public final DateTimePath<java.time.Instant> completedAt = createDateTime("completedAt", java.time.Instant.class);

    public final NumberPath<Long> completedBy = createNumber("completedBy", Long.class);

    //inherited
    public final DateTimePath<java.time.Instant> createdAt = _super.createdAt;

    public final NumberPath<Long> createdBy = createNumber("createdBy", Long.class);

    public final NumberPath<Long> id = createNumber("id", Long.class);

    public final ListPath<StockCountLine, QStockCountLine> lines = this.<StockCountLine, QStockCountLine>createList("lines", StockCountLine.class, QStockCountLine.class, PathInits.DIRECT2);

    public final StringPath memo = createString("memo");

    public final EnumPath<StockCountStatus> status = createEnum("status", StockCountStatus.class);

    public final NumberPath<Long> storeId = createNumber("storeId", Long.class);

    //inherited
    public final DateTimePath<java.time.Instant> updatedAt = _super.updatedAt;

    public final NumberPath<Long> version = createNumber("version", Long.class);

    public final NumberPath<Long> warehouseId = createNumber("warehouseId", Long.class);

    public QStockCount(String variable) {
        super(StockCount.class, forVariable(variable));
    }

    public QStockCount(Path<? extends StockCount> path) {
        super(path.getType(), path.getMetadata());
    }

    public QStockCount(PathMetadata metadata) {
        super(StockCount.class, metadata);
    }

}

