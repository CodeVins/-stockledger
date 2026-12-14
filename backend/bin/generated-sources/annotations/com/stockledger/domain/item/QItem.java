package com.stockledger.domain.item;

import static com.querydsl.core.types.PathMetadataFactory.*;

import com.querydsl.core.types.dsl.*;

import com.querydsl.core.types.PathMetadata;
import javax.annotation.processing.Generated;
import com.querydsl.core.types.Path;


/**
 * QItem is a Querydsl query type for Item
 */
@Generated("com.querydsl.codegen.DefaultEntitySerializer")
public class QItem extends EntityPathBase<Item> {

    private static final long serialVersionUID = -1525984288L;

    public static final QItem item = new QItem("item");

    public final com.stockledger.global.common.QBaseTimeEntity _super = new com.stockledger.global.common.QBaseTimeEntity(this);

    public final BooleanPath active = createBoolean("active");

    public final StringPath barcode = createString("barcode");

    public final StringPath category = createString("category");

    //inherited
    public final DateTimePath<java.time.Instant> createdAt = _super.createdAt;

    public final NumberPath<Long> id = createNumber("id", Long.class);

    public final StringPath name = createString("name");

    public final StringPath sku = createString("sku");

    public final NumberPath<Long> storeId = createNumber("storeId", Long.class);

    public final StringPath unit = createString("unit");

    //inherited
    public final DateTimePath<java.time.Instant> updatedAt = _super.updatedAt;

    public QItem(String variable) {
        super(Item.class, forVariable(variable));
    }

    public QItem(Path<? extends Item> path) {
        super(path.getType(), path.getMetadata());
    }

    public QItem(PathMetadata metadata) {
        super(Item.class, metadata);
    }

}

