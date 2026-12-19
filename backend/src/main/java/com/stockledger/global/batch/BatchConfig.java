package com.stockledger.global.batch;

import com.stockledger.domain.purchase.AutoReorderService;
import com.stockledger.domain.report.LedgerReconcileService;
import com.stockledger.domain.report.MonthlyCloseService;
import com.stockledger.domain.report.dto.LedgerMismatch;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.core.scope.context.StepSynchronizationManager;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.batch.item.ItemWriter;
import org.springframework.batch.item.support.ListItemReader;
import org.springframework.batch.repeat.RepeatStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * 배치 잡. 둘 다 Job 파라미터 runDate(LocalDate, KST)로 실행 — 같은 runDate로 다시 돌리면
 * Spring Batch가 JobInstanceAlreadyCompleteException으로 거부한다(같은 날 중복 실행 방지 1겹).
 */
@Slf4j
@Configuration
public class BatchConfig {

    /** 매장마다 자동 발주 초안. chunk 1 = 매장 단위 트랜잭션, 실패한 매장은 skip하고 나머지는 진행. */
    @Bean
    public Job autoReorderJob(JobRepository jobRepository, Step autoReorderStep) {
        return new JobBuilder("autoReorderJob", jobRepository).start(autoReorderStep).build();
    }

    @Bean
    public Step autoReorderStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
                                ListItemReader<Long> storeIdReader, AutoReorderService autoReorderService) {
        ItemWriter<Long> writer = chunk -> {
            for (Long storeId : chunk) {
                List<Long> created = autoReorderService.draftFor(storeId);
                if (!created.isEmpty()) {
                    log.info("자동 발주 초안 storeId={} purchaseOrderIds={}", storeId, created);
                }
            }
        };
        return storeStep("autoReorderStep", jobRepository, transactionManager, storeIdReader, writer);
    }

    /** 실행마다 매장 목록을 새로 읽는다(StepScope). */
    @Bean
    @StepScope
    public ListItemReader<Long> storeIdReader(JdbcTemplate jdbc) {
        return new ListItemReader<>(jdbc.queryForList("SELECT id FROM store ORDER BY id", Long.class));
    }

    /** 24시간 지난 Idempotency-Key 삭제. 삭제 건수는 writeCount. */
    @Bean
    public Job idempotencyCleanupJob(JobRepository jobRepository, Step idempotencyCleanupStep) {
        return new JobBuilder("idempotencyCleanupJob", jobRepository).start(idempotencyCleanupStep).build();
    }

    @Bean
    public Step idempotencyCleanupStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
                                       JdbcTemplate jdbc) {
        return new StepBuilder("idempotencyCleanupStep", jobRepository)
                .tasklet((contribution, chunkContext) -> {
                    int deleted = jdbc.update(
                            "DELETE FROM idempotency_record WHERE created_at < now() - interval '24 hours'");
                    contribution.incrementWriteCount(deleted);
                    log.info("오래된 Idempotency-Key {}건 삭제", deleted);
                    return RepeatStatus.FINISHED;
                }, transactionManager)
                .build();
    }

    /** 매월 1일: runDate의 전월을 매장마다 마감(스냅샷). 재실행해도 기존 스냅샷은 그대로. */
    @Bean
    public Job monthlyCloseJob(JobRepository jobRepository, Step monthlyCloseStep) {
        return new JobBuilder("monthlyCloseJob", jobRepository).start(monthlyCloseStep).build();
    }

    @Bean
    public Step monthlyCloseStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
                                 ListItemReader<Long> storeIdReader, ItemWriter<Long> monthlyCloseWriter) {
        return storeStep("monthlyCloseStep", jobRepository, transactionManager, storeIdReader, monthlyCloseWriter);
    }

    @Bean
    @StepScope
    public ItemWriter<Long> monthlyCloseWriter(MonthlyCloseService closeService,
                                               @Value("#{jobParameters['runDate']}") LocalDate runDate) {
        YearMonth month = YearMonth.from(runDate).minusMonths(1);
        return chunk -> {
            for (Long storeId : chunk) {
                int rows = closeService.close(storeId, month);
                log.info("월 마감 storeId={} month={} rows={}", storeId, month, rows);
            }
        };
    }

    /** 매일: 원장 합계와 잔액 비교. 불일치는 ERROR 로그, 건수는 StepExecution 컨텍스트 mismatchCount. */
    @Bean
    public Job ledgerReconcileJob(JobRepository jobRepository, Step ledgerReconcileStep) {
        return new JobBuilder("ledgerReconcileJob", jobRepository).start(ledgerReconcileStep).build();
    }

    @Bean
    public Step ledgerReconcileStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
                                    ListItemReader<Long> storeIdReader, LedgerReconcileService reconcileService) {
        ItemWriter<Long> writer = chunk -> {
            for (Long storeId : chunk) {
                List<LedgerMismatch> found = reconcileService.mismatches(storeId);
                for (LedgerMismatch m : found) {
                    log.error("원장·잔액 불일치 kind={} storeId={} itemId={} warehouseId={} expected={} onHand={}",
                            m.kind(), storeId, m.itemId(), m.warehouseId(), m.ledgerSum(), m.onHand());
                }
                ExecutionContext ctx = StepSynchronizationManager.getContext().getStepExecution().getExecutionContext();
                ctx.putLong("mismatchCount", ctx.getLong("mismatchCount", 0L) + found.size());
            }
        };
        return storeStep("ledgerReconcileStep", jobRepository, transactionManager, storeIdReader, writer);
    }

    /** 매장 단위 chunk 1, 실패한 매장은 skip하고 로그. */
    private static Step storeStep(String name, JobRepository jobRepository, PlatformTransactionManager tm,
                                  ListItemReader<Long> reader, ItemWriter<Long> writer) {
        return new StepBuilder(name, jobRepository)
                .<Long, Long>chunk(1, tm)
                .reader(reader)
                .writer(writer)
                .faultTolerant()
                .skip(Exception.class)
                .skipLimit(Integer.MAX_VALUE)
                .listener(new StoreSkipLogger())
                .build();
    }

    private static class StoreSkipLogger implements org.springframework.batch.core.SkipListener<Long, Long> {
        @Override
        public void onSkipInWrite(Long storeId, Throwable t) {
            log.warn("배치 처리 실패로 매장 건너뜀 storeId={}: {}", storeId, t.toString());
        }
    }
}
