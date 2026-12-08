package com.stockledger.global.batch;

import com.stockledger.domain.purchase.AutoReorderService;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.support.ListItemReader;
import org.springframework.batch.repeat.RepeatStatus;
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
        return new StepBuilder("autoReorderStep", jobRepository)
                .<Long, Long>chunk(1, transactionManager)
                .reader(storeIdReader)
                .writer(chunk -> {
                    for (Long storeId : chunk) {
                        List<Long> created = autoReorderService.draftFor(storeId);
                        if (!created.isEmpty()) {
                            log.info("자동 발주 초안 storeId={} purchaseOrderIds={}", storeId, created);
                        }
                    }
                })
                .faultTolerant()
                .skip(Exception.class)
                .skipLimit(Integer.MAX_VALUE)
                .listener(new StoreSkipLogger())
                .build();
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

    private static class StoreSkipLogger implements org.springframework.batch.core.SkipListener<Long, Long> {
        @Override
        public void onSkipInWrite(Long storeId, Throwable t) {
            log.warn("자동 발주 실패로 매장 건너뜀 storeId={}: {}", storeId, t.toString());
        }
    }
}
