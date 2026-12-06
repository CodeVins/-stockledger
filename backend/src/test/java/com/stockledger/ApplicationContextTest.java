package com.stockledger;

import static org.assertj.core.api.Assertions.assertThat;

import com.querydsl.jpa.impl.JPAQueryFactory;
import com.stockledger.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

@IntegrationTest
class ApplicationContextTest {

    @Autowired JdbcTemplate jdbc;
    @Autowired JPAQueryFactory queryFactory;

    @Test
    void flyway_V1이_적용되어_기준정보_테이블이_존재한다() {
        Integer count = jdbc.queryForObject("""
                select count(*) from information_schema.tables
                where table_schema = 'public'
                  and table_name in ('store','member','warehouse','supplier','item','stock_policy')
                """, Integer.class);
        assertThat(count).isEqualTo(6);
        assertThat(queryFactory).isNotNull();
    }
}
