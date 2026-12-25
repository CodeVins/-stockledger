package com.stockledger.domain.item;

import static com.stockledger.domain.item.QItem.item;

import com.querydsl.core.types.Projections;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.stockledger.domain.item.dto.ItemResponse;
import com.stockledger.domain.item.dto.ItemSearchCondition;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.util.StringUtils;

/** 품목 동적 검색. 필요한 컬럼만 DTO로 프로젝션하고, count 쿼리는 필요할 때만 실행한다. */
@RequiredArgsConstructor
public class ItemRepositoryImpl implements ItemRepositoryCustom {

    private final JPAQueryFactory queryFactory;

    @Override
    public Page<ItemResponse> search(Long storeId, ItemSearchCondition cond, Pageable pageable) {
        BooleanExpression[] where = {
                item.storeId.eq(storeId),
                keywordContains(cond.keyword()),
                categoryEq(cond.category()),
                activeEq(cond.active())
        };

        List<ItemResponse> content = queryFactory
                .select(Projections.constructor(ItemResponse.class,
                        item.id, item.sku, item.name, item.unit, item.category, item.barcode, item.active,
                        item.lotTracked, item.packName, item.packSize))
                .from(item)
                .where(where)
                .orderBy(item.id.asc())
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        return PageableExecutionUtils.getPage(content, pageable,
                () -> queryFactory.select(item.count()).from(item).where(where).fetchOne());
    }

    private BooleanExpression keywordContains(String keyword) {
        if (!StringUtils.hasText(keyword)) {
            return null;
        }
        String k = keyword.trim();
        return item.sku.containsIgnoreCase(k).or(item.name.containsIgnoreCase(k)).or(item.barcode.eq(k));
    }

    private BooleanExpression categoryEq(String category) {
        return StringUtils.hasText(category) ? item.category.eq(category.trim()) : null;
    }

    private BooleanExpression activeEq(Boolean active) {
        return active == null ? null : item.active.eq(active);
    }
}
