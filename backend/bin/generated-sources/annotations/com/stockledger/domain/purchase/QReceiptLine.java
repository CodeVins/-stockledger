package com.stockledger.domain.purchase;

import static com.querydsl.core.types.PathMetadataFactory.*;

import com.querydsl.core.types.dsl.*;

import com.querydsl.core.types.PathMetadata;
import javax.annotation.processing.Generated;
import com.querydsl.core.types.Path;
import com.querydsl.core.types.dsl.PathInits;


/**
 * QReceiptLine is a Querydsl query type for ReceiptLine
 */
@Generated("com.querydsl.codegen.DefaultEntitySerializer")
public class QReceiptLine extends EntityPathBase<ReceiptLine> {

    private static final long serialVersionUID = 1067822797L;

    private static final PathInits INITS = PathInits.DIRECT2;

    public static final QReceiptLine receiptLine = new QReceiptLine("receiptLine");

    public final NumberPath<Long> id = createNumber("id", Long.class);

    public final NumberPath<Long> ledgerId = createNumber("ledgerId", Long.class);

    public final NumberPath<Long> poLineId = createNumber("poLineId", Long.class);

    public final NumberPath<java.math.BigDecimal> qty = createNumber("qty", java.math.BigDecimal.class);

    public final QReceipt receipt;

    public QReceiptLine(String variable) {
        this(ReceiptLine.class, forVariable(variable), INITS);
    }

    public QReceiptLine(Path<? extends ReceiptLine> path) {
        this(path.getType(), path.getMetadata(), PathInits.getFor(path.getMetadata(), INITS));
    }

    public QReceiptLine(PathMetadata metadata) {
        this(metadata, PathInits.getFor(metadata, INITS));
    }

    public QReceiptLine(PathMetadata metadata, PathInits inits) {
        this(ReceiptLine.class, metadata, inits);
    }

    public QReceiptLine(Class<? extends ReceiptLine> type, PathMetadata metadata, PathInits inits) {
        super(type, metadata, inits);
        this.receipt = inits.isInitialized("receipt") ? new QReceipt(forProperty("receipt")) : null;
    }

}

