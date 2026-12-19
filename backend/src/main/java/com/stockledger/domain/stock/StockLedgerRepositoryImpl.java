package com.stockledger.domain.stock;

import static com.stockledger.domain.item.QItem.item;
import static com.stockledger.domain.member.QMember.member;
import static com.stockledger.domain.stock.QStockLedger.stockLedger;
import static com.stockledger.domain.stock.QStockLot.stockLot;
import static com.stockledger.domain.warehouse.QWarehouse.warehouse;

import com.querydsl.core.types.Projections;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.stockledger.domain.stock.dto.LedgerRow;
import com.stockledger.domain.stock.dto.LedgerSearchCondition;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.support.PageableExecutionUtils;

/** 원장 이력(품목별 또는 매장 전체): 최신순, 처리자 이름·창고 이름을 붙이고, 정정됐는지(reversed)를 서브쿼리로 계산. */
@RequiredArgsConstructor
public class StockLedgerRepositoryImpl implements StockLedgerRepositoryCustom {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

    private final JPAQueryFactory queryFactory;

    @Override
    public Page<LedgerRow> search(Long storeId, Long itemId, LedgerSearchCondition cond, Pageable pageable) {
        QStockLedger correction = new QStockLedger("correction");
        BooleanExpression[] where = {
                stockLedger.storeId.eq(storeId),
                itemId == null ? null : stockLedger.itemId.eq(itemId),
                cond.warehouseId() == null ? null : stockLedger.warehouseId.eq(cond.warehouseId()),
                cond.memberId() == null ? null : stockLedger.createdBy.eq(cond.memberId()),
                fromInclusive(cond.from()),
                toInclusive(cond.to())
        };

        List<LedgerRow> content = queryFactory
                .select(Projections.constructor(LedgerRow.class,
                        stockLedger.id, stockLedger.occurredAt, item.id, item.sku, item.name, item.unit,
                        warehouse.id, warehouse.name, stockLedger.type,
                        stockLedger.reason, stockLedger.qty, stockLedger.memo, member.id, member.name,
                        stockLedger.reversalOf,
                        JPAExpressions.selectOne().from(correction)
                                .where(correction.reversalOf.eq(stockLedger.id)).exists(),
                        JPAExpressions.select(stockLot.expiresOn).from(stockLot).where(stockLot.id.eq(stockLedger.lotId))))
                .from(stockLedger)
                .join(item).on(item.id.eq(stockLedger.itemId))
                .join(warehouse).on(warehouse.id.eq(stockLedger.warehouseId))
                .join(member).on(member.id.eq(stockLedger.createdBy))
                .where(where)
                .orderBy(stockLedger.occurredAt.desc(), stockLedger.id.desc())
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        return PageableExecutionUtils.getPage(content, pageable,
                () -> queryFactory.select(stockLedger.count()).from(stockLedger).where(where).fetchOne());
    }

    private BooleanExpression fromInclusive(LocalDate from) {
        return from == null ? null : stockLedger.occurredAt.goe(from.atStartOfDay(BUSINESS_ZONE).toInstant());
    }

    /** to 당일 23:59:59.999까지 포함 = 다음 날 0시 미만. */
    private BooleanExpression toInclusive(LocalDate to) {
        return to == null ? null : stockLedger.occurredAt.lt(to.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant());
    }
}
