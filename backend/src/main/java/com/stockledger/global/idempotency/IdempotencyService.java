package com.stockledger.global.idempotency;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 같은 Idempotency-Key 요청은 한 번만 처리한다. 업무와 같은 트랜잭션에서:
 * 키를 먼저 INSERT(ON CONFLICT DO NOTHING) → 새 키면 업무 실행 후 응답 저장,
 * 이미 있으면 저장된 응답 반환. 동시에 같은 키가 오면 두 번째는 첫 번째 커밋까지 INSERT에서 대기한다.
 * 업무가 실패하면 키 기록도 롤백돼 같은 키로 재시도할 수 있다.
 */
@Service
@RequiredArgsConstructor
public class IdempotencyService {

    private static final int MAX_KEY_LENGTH = 100;

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    @Transactional(propagation = Propagation.MANDATORY)
    public <T> T run(Long storeId, String key, String requestFingerprint, Class<T> responseType, Supplier<T> action) {
        if (key == null || key.isBlank() || key.length() > MAX_KEY_LENGTH) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REQUIRED);
        }
        String hash = sha256(requestFingerprint);
        int inserted = jdbc.update("""
                INSERT INTO idempotency_record(store_id, idem_key, request_hash) VALUES (?, ?, ?)
                ON CONFLICT (store_id, idem_key) DO NOTHING
                """, storeId, key, hash);

        if (inserted == 0) {
            return replay(storeId, key, hash, responseType);
        }
        T response = action.get();
        jdbc.update("UPDATE idempotency_record SET response_status = 201, response_body = ? "
                + "WHERE store_id = ? AND idem_key = ?", toJson(response), storeId, key);
        return response;
    }

    private <T> T replay(Long storeId, String key, String hash, Class<T> responseType) {
        record Stored(String hash, String body) {
        }
        Stored stored = jdbc.queryForObject(
                "SELECT request_hash, response_body FROM idempotency_record WHERE store_id = ? AND idem_key = ?",
                (rs, i) -> new Stored(rs.getString(1), rs.getString(2)), storeId, key);
        if (!stored.hash().equals(hash)) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }
        try {
            return objectMapper.readValue(stored.body(), responseType);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("저장된 멱등 응답을 읽을 수 없습니다", e);
        }
    }

    private String toJson(Object response) {
        try {
            return objectMapper.writeValueAsString(response);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("멱등 응답 직렬화 실패", e);
        }
    }

    private static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
