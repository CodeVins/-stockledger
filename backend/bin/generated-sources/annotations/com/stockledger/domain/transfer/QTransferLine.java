package com.stockledger.domain.transfer;

import static com.querydsl.core.types.PathMetadataFactory.*;

import com.querydsl.core.types.dsl.*;

import com.querydsl.core.types.PathMetadata;
import javax.annotation.processing.Generated;
import com.querydsl.core.types.Path;
import com.querydsl.core.types.dsl.PathInits;


/**
 * QTransferLine is a Querydsl query type for TransferLine
 */
@Generated("com.querydsl.codegen.DefaultEntitySerializer")
public class QTransferLine extends EntityPathBase<TransferLine> {

    private static final long serialVersionUID = 989881204L;

    private static final PathInits INITS = PathInits.DIRECT2;

    public static final QTransferLine transferLine = new QTransferLine("transferLine");

    public final NumberPath<Long> id = createNumber("id", Long.class);

    public final NumberPath<Long> itemId = createNumber("itemId", Long.class);

    public final NumberPath<java.math.BigDecimal> lostQty = createNumber("lostQty", java.math.BigDecimal.class);

    public final NumberPath<java.math.BigDecimal> qty = createNumber("qty", java.math.BigDecimal.class);

    public final NumberPath<java.math.BigDecimal> receivedQty = createNumber("receivedQty", java.math.BigDecimal.class);

    public final QTransfer transfer;

    public QTransferLine(String variable) {
        this(TransferLine.class, forVariable(variable), INITS);
    }

    public QTransferLine(Path<? extends TransferLine> path) {
        this(path.getType(), path.getMetadata(), PathInits.getFor(path.getMetadata(), INITS));
    }

    public QTransferLine(PathMetadata metadata) {
        this(metadata, PathInits.getFor(metadata, INITS));
    }

    public QTransferLine(PathMetadata metadata, PathInits inits) {
        this(TransferLine.class, metadata, inits);
    }

    public QTransferLine(Class<? extends TransferLine> type, PathMetadata metadata, PathInits inits) {
        super(type, metadata, inits);
        this.transfer = inits.isInitialized("transfer") ? new QTransfer(forProperty("transfer")) : null;
    }

}

