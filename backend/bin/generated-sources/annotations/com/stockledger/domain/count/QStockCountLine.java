package com.stockledger.domain.count;

import static com.querydsl.core.types.PathMetadataFactory.*;

import com.querydsl.core.types.dsl.*;

import com.querydsl.core.types.PathMetadata;
import javax.annotation.processing.Generated;
import com.querydsl.core.types.Path;
import com.querydsl.core.types.dsl.PathInits;


/**
 * QStockCountLine is a Querydsl query type for StockCountLine
 */
@Generated("com.querydsl.codegen.DefaultEntitySerializer")
public class QStockCountLine extends EntityPathBase<StockCountLine> {

    private static final long serialVersionUID = 1747489818L;

    private static final PathInits INITS = PathInits.DIRECT2;

    public static final QStockCountLine stockCountLine = new QStockCountLine("stockCountLine");

    public final NumberPath<java.math.BigDecimal> bookQty = createNumber("bookQty", java.math.BigDecimal.class);

    public final QStockCount count;

    public final DateTimePath<java.time.Instant> countedAt = createDateTime("countedAt", java.time.Instant.class);

    public final NumberPath<Long> countedBy = createNumber("countedBy", Long.class);

    public final NumberPath<java.math.BigDecimal> countedQty = createNumber("countedQty", java.math.BigDecimal.class);

    public final NumberPath<Long> id = createNumber("id", Long.class);

    public final NumberPath<Long> itemId = createNumber("itemId", Long.class);

    public QStockCountLine(String variable) {
        this(StockCountLine.class, forVariable(variable), INITS);
    }

    public QStockCountLine(Path<? extends StockCountLine> path) {
        this(path.getType(), path.getMetadata(), PathInits.getFor(path.getMetadata(), INITS));
    }

    public QStockCountLine(PathMetadata metadata) {
        this(metadata, PathInits.getFor(metadata, INITS));
    }

    public QStockCountLine(PathMetadata metadata, PathInits inits) {
        this(StockCountLine.class, metadata, inits);
    }

    public QStockCountLine(Class<? extends StockCountLine> type, PathMetadata metadata, PathInits inits) {
        super(type, metadata, inits);
        this.count = inits.isInitialized("count") ? new QStockCount(forProperty("count")) : null;
    }

}

