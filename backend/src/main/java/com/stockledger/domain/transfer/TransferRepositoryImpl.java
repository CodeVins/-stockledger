package com.stockledger.domain.transfer;

import static com.stockledger.domain.transfer.QTransfer.transfer;
import static com.stockledger.domain.transfer.QTransferLine.transferLine;

import com.querydsl.core.types.Projections;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.stockledger.domain.transfer.dto.TransferSearchCondition;
import com.stockledger.domain.transfer.dto.TransferSummary;
import com.stockledger.domain.warehouse.QWarehouse;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.support.PageableExecutionUtils;

/** 이동 목록: 최신순 고정, 출발·도착 창고 이름, 줄 수, 손실 여부. */
@RequiredArgsConstructor
public class TransferRepositoryImpl implements TransferRepositoryCustom {

    private static final QWarehouse fromWh = new QWarehouse("fromWh");
    private static final QWarehouse toWh = new QWarehouse("toWh");

    private final JPAQueryFactory queryFactory;

    @Override
    public Page<TransferSummary> search(Long storeId, TransferSearchCondition cond, Pageable pageable) {
        BooleanExpression[] where = {
                transfer.storeId.eq(storeId),
                cond.status() == null ? null : transfer.status.eq(cond.status()),
                cond.fromWarehouseId() == null ? null : transfer.fromWarehouseId.eq(cond.fromWarehouseId()),
                cond.toWarehouseId() == null ? null : transfer.toWarehouseId.eq(cond.toWarehouseId())
        };

        List<TransferSummary> content = queryFactory
                .select(Projections.constructor(TransferSummary.class,
                        transfer.id, transfer.status, fromWh.name, toWh.name,
                        JPAExpressions.select(transferLine.count()).from(transferLine)
                                .where(transferLine.transfer.id.eq(transfer.id)),
                        JPAExpressions.selectOne().from(transferLine)
                                .where(transferLine.transfer.id.eq(transfer.id),
                                        transferLine.lostQty.gt(BigDecimal.ZERO))
                                .exists(),
                        transfer.requestedAt))
                .from(transfer)
                .join(fromWh).on(fromWh.id.eq(transfer.fromWarehouseId))
                .join(toWh).on(toWh.id.eq(transfer.toWarehouseId))
                .where(where)
                .orderBy(transfer.createdAt.desc(), transfer.id.desc())
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        return PageableExecutionUtils.getPage(content, pageable,
                () -> queryFactory.select(transfer.count()).from(transfer).where(where).fetchOne());
    }
}
