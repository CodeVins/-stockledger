package com.stockledger.domain.stock;

import static com.stockledger.domain.item.QItem.item;
import static com.stockledger.domain.item.policy.QStockPolicy.stockPolicy;
import static com.stockledger.domain.stock.QStockBalance.stockBalance;
import static com.stockledger.domain.warehouse.QWarehouse.warehouse;

import com.querydsl.core.types.Projections;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.core.types.dsl.NumberExpression;
import com.querydsl.jpa.impl.JPAQuery;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.stockledger.domain.stock.dto.StockRow;
import com.stockledger.domain.stock.dto.StockSearchCondition;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.util.StringUtils;

/**
 * 현재고 목록: 잔액 행 기준으로 품목·창고를 붙이고 정책은 left join.
 * 정책을 저장할 때 0 잔액 행을 만들어 두므로(StockPolicyService) 재고 0인 정책 품목도 여기 나온다.
 */
@RequiredArgsConstructor
public class StockBalanceRepositoryImpl implements StockBalanceRepositoryCustom {

    private final JPAQueryFactory queryFactory;

    @Override
    public Page<StockRow> search(Long storeId, StockSearchCondition cond, Pageable pageable) {
        NumberExpression<BigDecimal> available = stockBalance.onHand.subtract(stockBalance.allocated);
        BooleanExpression[] where = {
                stockBalance.storeId.eq(storeId),
                cond.warehouseId() == null ? null : stockBalance.warehouseId.eq(cond.warehouseId()),
                keywordContains(cond.keyword()),
                Boolean.TRUE.equals(cond.belowSafety())
                        ? stockPolicy.safetyStock.isNotNull().and(available.lt(stockPolicy.safetyStock))
                        : null
        };

        List<StockRow> content = joined(queryFactory.select(Projections.constructor(StockRow.class,
                        item.id, item.sku, item.name, item.unit, warehouse.id, warehouse.name,
                        stockBalance.onHand, stockBalance.allocated, available, stockBalance.inTransit,
                        stockPolicy.safetyStock)))
                .where(where)
                .orderBy(item.sku.asc(), warehouse.name.asc())
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        return PageableExecutionUtils.getPage(content, pageable,
                () -> joined(queryFactory.select(stockBalance.count())).where(where).fetchOne());
    }

    private <T> JPAQuery<T> joined(JPAQuery<T> select) {
        return select.from(stockBalance)
                .join(item).on(item.id.eq(stockBalance.itemId))
                .join(warehouse).on(warehouse.id.eq(stockBalance.warehouseId))
                .leftJoin(stockPolicy).on(stockPolicy.itemId.eq(stockBalance.itemId)
                        .and(stockPolicy.warehouseId.eq(stockBalance.warehouseId)));
    }

    private BooleanExpression keywordContains(String keyword) {
        if (!StringUtils.hasText(keyword)) {
            return null;
        }
        String k = keyword.trim();
        return item.sku.containsIgnoreCase(k).or(item.name.containsIgnoreCase(k)).or(item.barcode.eq(k));
    }
}
