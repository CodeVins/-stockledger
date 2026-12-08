package com.stockledger.global.batch;

import static com.stockledger.domain.report.ReportFixtures.insertLedger;
import static com.stockledger.global.batch.BatchTestSupport.params;
import static com.stockledger.global.batch.BatchTestSupport.uniqueDate;
import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.core.repository.JobInstanceAlreadyCompleteException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class MonthlyCloseJobTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JobLauncher jobLauncher;
    @Autowired @Qualifier("monthlyCloseJob") Job monthlyCloseJob;

    @Test
    void runDate의_전월을_마감() throws Exception {
        Owner owner = signup(mvc);
        long wh = createWarehouse(mvc, owner.token(), "본점");
        long item = createItem(mvc, owner.token(), "BEAN", "원두");
        insertLedger(jdbc, owner.storeId(), owner.memberId(), item, wh, "RECEIPT", null, "3",
                Instant.parse("1990-01-01T00:00:00Z"));
        LocalDate date = uniqueDate();

        assertThat(jobLauncher.run(monthlyCloseJob, params(date)).getStatus()).isEqualTo(BatchStatus.COMPLETED);

        BigDecimal closing = jdbc.queryForObject(
                "select closing_qty from monthly_stock_snapshot where store_id = ? and month = ?", BigDecimal.class,
                owner.storeId(), Date.valueOf(date.withDayOfMonth(1).minusMonths(1)));
        assertThat(closing).isEqualByComparingTo("3");
    }

    @Test
    void 같은_runDate_재실행은_JobInstanceAlreadyCompleteException() throws Exception {
        LocalDate date = uniqueDate();
        jobLauncher.run(monthlyCloseJob, params(date));
        assertThatThrownBy(() -> jobLauncher.run(monthlyCloseJob, params(date)))
                .isInstanceOf(JobInstanceAlreadyCompleteException.class);
    }
}
