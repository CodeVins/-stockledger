package com.stockledger.domain.transfer;

import static com.querydsl.core.types.PathMetadataFactory.*;

import com.querydsl.core.types.dsl.*;

import com.querydsl.core.types.PathMetadata;
import javax.annotation.processing.Generated;
import com.querydsl.core.types.Path;
import com.querydsl.core.types.dsl.PathInits;


/**
 * QTransfer is a Querydsl query type for Transfer
 */
@Generated("com.querydsl.codegen.DefaultEntitySerializer")
public class QTransfer extends EntityPathBase<Transfer> {

    private static final long serialVersionUID = 782430048L;

    public static final QTransfer transfer = new QTransfer("transfer");

    public final com.stockledger.global.common.QBaseTimeEntity _super = new com.stockledger.global.common.QBaseTimeEntity(this);

    public final DateTimePath<java.time.Instant> canceledAt = createDateTime("canceledAt", java.time.Instant.class);

    public final NumberPath<Long> canceledBy = createNumber("canceledBy", Long.class);

    //inherited
    public final DateTimePath<java.time.Instant> createdAt = _super.createdAt;

    public final NumberPath<Long> fromWarehouseId = createNumber("fromWarehouseId", Long.class);

    public final NumberPath<Long> id = createNumber("id", Long.class);

    public final ListPath<TransferLine, QTransferLine> lines = this.<TransferLine, QTransferLine>createList("lines", TransferLine.class, QTransferLine.class, PathInits.DIRECT2);

    public final StringPath memo = createString("memo");

    public final DateTimePath<java.time.Instant> receivedAt = createDateTime("receivedAt", java.time.Instant.class);

    public final NumberPath<Long> receivedBy = createNumber("receivedBy", Long.class);

    public final DateTimePath<java.time.Instant> requestedAt = createDateTime("requestedAt", java.time.Instant.class);

    public final NumberPath<Long> requestedBy = createNumber("requestedBy", Long.class);

    public final DateTimePath<java.time.Instant> shippedAt = createDateTime("shippedAt", java.time.Instant.class);

    public final NumberPath<Long> shippedBy = createNumber("shippedBy", Long.class);

    public final EnumPath<TransferStatus> status = createEnum("status", TransferStatus.class);

    public final NumberPath<Long> storeId = createNumber("storeId", Long.class);

    public final NumberPath<Long> toWarehouseId = createNumber("toWarehouseId", Long.class);

    //inherited
    public final DateTimePath<java.time.Instant> updatedAt = _super.updatedAt;

    public final NumberPath<Long> version = createNumber("version", Long.class);

    public QTransfer(String variable) {
        super(Transfer.class, forVariable(variable));
    }

    public QTransfer(Path<? extends Transfer> path) {
        super(path.getType(), path.getMetadata());
    }

    public QTransfer(PathMetadata metadata) {
        super(Transfer.class, metadata);
    }

}

