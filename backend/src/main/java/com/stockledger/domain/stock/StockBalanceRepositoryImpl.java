package com.stockledger.domain.stock;

import static com.stockledger.domain.item.QItem.item;
import static com.stockledger.domain.item.policy.QStockPolicy.stockPolicy;
import static com.stockledger.domain.stock.QStockBalance.stockBalance;
import static com.stockledger.domain.stock.QStockLot.stockLot;
import static com.stockledger.domain.warehouse.QWarehouse.warehouse;

import com.querydsl.core.types.ExpressionUtils;
import com.querydsl.core.types.Order;
import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.Predicate;
import com.querydsl.core.types.Projections;
import com.querydsl.core.types.SubQueryExpression;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.core.types.dsl.CaseBuilder;
import com.querydsl.core.types.dsl.Expressions;
import com.querydsl.core.types.dsl.NumberExpression;
import com.querydsl.core.types.dsl.StringExpression;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQuery;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.stockledger.domain.stock.dto.CategoryCount;
import com.stockledger.domain.stock.dto.StockRow;
import com.stockledger.domain.stock.dto.StockSearchCondition;
import com.stockledger.domain.stock.dto.StockSort;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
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

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final JPAQueryFactory queryFactory;

    @Override
    public Page<StockRow> search(Long storeId, StockSearchCondition cond, Pageable pageable) {
        Predicate where = ExpressionUtils.allOf(baseWhere(storeId, cond), categoryWhere(cond));
        SubQueryExpression<LocalDate> nextExpiry = JPAExpressions.select(stockLot.expiresOn.min()).from(stockLot)
                .where(sameLot(), stockLot.onHand.gt(BigDecimal.ZERO));

        List<StockRow> content = joined(queryFactory.select(Projections.constructor(StockRow.class,
                        item.id, item.sku, item.name, item.unit, warehouse.id, warehouse.name,
                        stockBalance.onHand, stockBalance.allocated, AVAILABLE, stockBalance.inTransit,
                        stockPolicy.safetyStock, item.lotTracked,
                        nextExpiry,
                        JPAExpressions.select(stockLot.onHand.sum().coalesce(BigDecimal.ZERO)).from(stockLot)
                                .where(sameLot(), stockLot.expiresOn.lt(LocalDate.now(KST))),
                        item.packName, item.packSize)))
                .where(where)
                .orderBy(order(cond.sort(), nextExpiry))
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        return PageableExecutionUtils.getPage(content, pageable,
                () -> joined(queryFactory.select(stockBalance.count())).where(where).fetchOne());
    }

    @Override
    public List<CategoryCount> categoryCounts(Long storeId, StockSearchCondition cond) {
        return joined(queryFactory.select(Projections.constructor(CategoryCount.class, CATEGORY, stockBalance.count())))
                .where(baseWhere(storeId, cond))
                .groupBy(CATEGORY)
                .orderBy(CATEGORY.asc().nullsLast())
                .fetch();
    }

    private static final NumberExpression<BigDecimal> AVAILABLE = stockBalance.onHand.subtract(stockBalance.allocated);
    private static final StringExpression CATEGORY = item.category.trim();

    /** 분류 조건을 뺀 공통 조건(현재고 목록과 분류별 건수가 같이 쓴다). */
    private Predicate baseWhere(Long storeId, StockSearchCondition cond) {
        return ExpressionUtils.allOf(
                stockBalance.storeId.eq(storeId),
                cond.warehouseId() == null ? null : stockBalance.warehouseId.eq(cond.warehouseId()),
                keywordContains(cond.keyword()),
                Boolean.TRUE.equals(cond.belowSafety())
                        ? stockPolicy.safetyStock.isNotNull().and(AVAILABLE.lt(stockPolicy.safetyStock))
                        : null);
    }

    private static BooleanExpression categoryWhere(StockSearchCondition cond) {
        if (Boolean.TRUE.equals(cond.uncategorized())) {
            return item.category.isNull();
        }
        return StringUtils.hasText(cond.category()) ? CATEGORY.eq(cond.category().trim()) : null;
    }

    /** 정렬 키 뒤에 이름(SKU 정렬은 SKU)·창고 이름·id로 동점 정리. */
    private static OrderSpecifier<?>[] order(StockSort sort, SubQueryExpression<LocalDate> nextExpiry) {
        List<OrderSpecifier<?>> o = new ArrayList<>();
        switch (sort == null ? StockSort.NAME : sort) {
            case SHORTAGE -> {
                BooleanExpression hasSafety = stockPolicy.safetyStock.gt(BigDecimal.ZERO);
                o.add(new CaseBuilder().when(hasSafety).then(0).otherwise(1).asc());
                o.add(new CaseBuilder().when(hasSafety).then(AVAILABLE.divide(stockPolicy.safetyStock))
                        .otherwise(Expressions.nullExpression(BigDecimal.class)).asc().nullsLast());
            }
            case AVAILABLE -> o.add(AVAILABLE.asc());
            case EXPIRY -> o.add(new OrderSpecifier<>(Order.ASC, nextExpiry, OrderSpecifier.NullHandling.NullsLast));
            default -> { }
        }
        o.add(sort == StockSort.SKU ? item.sku.asc() : item.name.asc());
        o.add(warehouse.name.asc());
        o.add(item.id.asc());
        o.add(warehouse.id.asc());
        return o.toArray(OrderSpecifier[]::new);
    }

    private static BooleanExpression sameLot() {
        return stockLot.itemId.eq(stockBalance.itemId).and(stockLot.warehouseId.eq(stockBalance.warehouseId));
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
