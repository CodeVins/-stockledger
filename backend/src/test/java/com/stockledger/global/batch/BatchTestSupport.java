package com.stockledger.global.batch;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;

/** 배치 테스트는 DB를 공유하므로 테스트마다 서로 다른 runDate를 쓴다. */
final class BatchTestSupport {

    private static final AtomicLong NEXT = new AtomicLong(LocalDate.of(2000, 1, 1).toEpochDay());

    private BatchTestSupport() {
    }

    static LocalDate uniqueDate() {
        return LocalDate.ofEpochDay(NEXT.getAndIncrement());
    }

    static JobParameters params(LocalDate runDate) {
        return new JobParametersBuilder().addLocalDate("runDate", runDate).toJobParameters();
    }
}
