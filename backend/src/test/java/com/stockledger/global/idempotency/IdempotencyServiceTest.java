package com.stockledger.global.idempotency;

import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import com.stockledger.support.IntegrationTest;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class IdempotencyServiceTest {

    record Result(long id, String note) {
    }

    @Autowired MockMvc mvc;
    @Autowired IdempotencyService idempotency;
    @Autowired PlatformTransactionManager txManager;

    long storeId;
    final AtomicInteger calls = new AtomicInteger();

    @BeforeEach
    void setUp() throws Exception {
        storeId = signup(mvc).storeId();
    }

    private Result run(long store, String key, String fingerprint, Supplier<Result> action) {
        return new TransactionTemplate(txManager).execute(s ->
                idempotency.run(store, key, fingerprint, Result.class, action));
    }

    private Supplier<Result> counting() {
        return () -> new Result(calls.incrementAndGet(), "처리됨");
    }

    private ErrorCode codeOf(Runnable r) {
        try {
            r.run();
        } catch (BusinessException e) {
            return e.getErrorCode();
        }
        return null;
    }

    @Test
    void 처음_요청은_action_실행_후_결과_저장() {
        assertThat(run(storeId, "k1", "POST /a {}", counting())).isEqualTo(new Result(1, "처리됨"));
        assertThat(calls).hasValue(1);
    }

    @Test
    void 같은_키_같은_요청은_action_없이_저장된_결과() {
        Result first = run(storeId, "k1", "POST /a {}", counting());
        Result second = run(storeId, "k1", "POST /a {}", counting());
        assertThat(second).isEqualTo(first);
        assertThat(calls).hasValue(1);
    }

    @Test
    void 같은_키_다른_요청은_422() {
        run(storeId, "k1", "POST /a {\"qty\":1}", counting());
        assertThat(codeOf(() -> run(storeId, "k1", "POST /a {\"qty\":2}", counting())))
                .isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        assertThat(ErrorCode.IDEMPOTENCY_KEY_REUSED.getStatus().value()).isEqualTo(422);
    }

    @Test
    void 다른_매장은_같은_키를_따로_쓴다() throws Exception {
        long otherStore = signup(mvc).storeId();
        run(storeId, "k1", "POST /a {}", counting());
        run(otherStore, "k1", "POST /a {}", counting());
        assertThat(calls).hasValue(2);
    }

    @Test
    void action이_예외면_기록도_롤백되어_재시도_가능() {
        assertThatThrownBy(() -> run(storeId, "k1", "POST /a {}", () -> {
            throw new BusinessException(ErrorCode.INSUFFICIENT_STOCK);
        })).isInstanceOf(BusinessException.class);
        assertThat(run(storeId, "k1", "POST /a {}", counting()).id()).isEqualTo(1);
    }

    @Test
    void 키가_없거나_101자면_400() {
        assertThat(codeOf(() -> run(storeId, null, "f", counting()))).isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REQUIRED);
        assertThat(codeOf(() -> run(storeId, " ", "f", counting()))).isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REQUIRED);
        assertThat(codeOf(() -> run(storeId, "x".repeat(101), "f", counting())))
                .isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REQUIRED);
        assertThat(run(storeId, "x".repeat(100), "f", counting())).isNotNull();
    }
}
