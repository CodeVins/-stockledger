package com.stockledger.domain.purchase;

import static com.querydsl.core.types.PathMetadataFactory.*;

import com.querydsl.core.types.dsl.*;

import com.querydsl.core.types.PathMetadata;
import javax.annotation.processing.Generated;
import com.querydsl.core.types.Path;
import com.querydsl.core.types.dsl.PathInits;


/**
 * QReceipt is a Querydsl query type for Receipt
 */
@Generated("com.querydsl.codegen.DefaultEntitySerializer")
public class QReceipt extends EntityPathBase<Receipt> {

    private static final long serialVersionUID = 232640313L;

    public static final QReceipt receipt = new QReceipt("receipt");

    public final NumberPath<Long> createdBy = createNumber("createdBy", Long.class);

    public final NumberPath<Long> id = createNumber("id", Long.class);

    public final ListPath<ReceiptLine, QReceiptLine> lines = this.<ReceiptLine, QReceiptLine>createList("lines", ReceiptLine.class, QReceiptLine.class, PathInits.DIRECT2);

    public final StringPath memo = createString("memo");

    public final NumberPath<Long> poId = createNumber("poId", Long.class);

    public final DateTimePath<java.time.Instant> receivedAt = createDateTime("receivedAt", java.time.Instant.class);

    public final NumberPath<Long> storeId = createNumber("storeId", Long.class);

    public QReceipt(String variable) {
        super(Receipt.class, forVariable(variable));
    }

    public QReceipt(Path<? extends Receipt> path) {
        super(path.getType(), path.getMetadata());
    }

    public QReceipt(PathMetadata metadata) {
        super(Receipt.class, metadata);
    }

}

