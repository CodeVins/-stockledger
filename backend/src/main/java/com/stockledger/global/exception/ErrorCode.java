package com.stockledger.global.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    // 공통
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "입력값이 올바르지 않습니다."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "권한이 없습니다."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 리소스를 찾을 수 없습니다."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 HTTP 메서드입니다."),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Content-Type은 application/json이어야 합니다."),
    CONFLICT(HttpStatus.CONFLICT, "다른 데이터와 충돌합니다. 다시 시도해 주세요."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다."),

    // 인증
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 올바르지 않습니다."),
    DUPLICATE_EMAIL(HttpStatus.CONFLICT, "이미 사용 중인 이메일입니다."),

    // 직원
    MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "직원을 찾을 수 없습니다."),
    CANNOT_MODIFY_OWNER(HttpStatus.BAD_REQUEST, "사장 계정의 역할이나 활성 상태는 바꿀 수 없습니다."),
    INVALID_ROLE(HttpStatus.BAD_REQUEST, "직원 역할은 MANAGER 또는 STAFF만 가능합니다."),
    WRONG_PASSWORD(HttpStatus.BAD_REQUEST, "현재 비밀번호가 올바르지 않습니다."),

    // 기준정보
    WAREHOUSE_NOT_FOUND(HttpStatus.NOT_FOUND, "창고를 찾을 수 없습니다."),
    DUPLICATE_WAREHOUSE_NAME(HttpStatus.CONFLICT, "같은 이름의 창고가 이미 있습니다."),
    SUPPLIER_NOT_FOUND(HttpStatus.NOT_FOUND, "공급처를 찾을 수 없습니다."),
    DUPLICATE_SUPPLIER_NAME(HttpStatus.CONFLICT, "같은 이름의 공급처가 이미 있습니다."),
    ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "품목을 찾을 수 없습니다."),
    DUPLICATE_SKU(HttpStatus.CONFLICT, "같은 SKU의 품목이 이미 있습니다."),

    // 재고
    INSUFFICIENT_STOCK(HttpStatus.CONFLICT, "가용 재고가 부족합니다."),
    STOCK_CONFLICT(HttpStatus.CONFLICT, "동시에 처리 중인 요청이 많습니다. 다시 시도해 주세요."),
    OPENING_NOT_ALLOWED(HttpStatus.CONFLICT, "이미 재고 기록이 있는 품목·창고에는 초기 재고를 등록할 수 없습니다."),
    INACTIVE_TARGET(HttpStatus.CONFLICT, "비활성 품목 또는 창고입니다."),
    LEDGER_NOT_FOUND(HttpStatus.NOT_FOUND, "원장 기록을 찾을 수 없습니다."),
    ALREADY_REVERSED(HttpStatus.CONFLICT, "이미 정정된 기록입니다."),
    CANNOT_REVERSE_CORRECTION(HttpStatus.CONFLICT, "정정 기록은 다시 정정할 수 없습니다."),
    REVERSE_NOT_ALLOWED(HttpStatus.CONFLICT, "발주·이동 문서에서 생긴 기록은 정정할 수 없습니다. 해당 문서에서 처리해 주세요."),

    // 발주
    PURCHASE_ORDER_NOT_FOUND(HttpStatus.NOT_FOUND, "발주서를 찾을 수 없습니다."),
    PO_LINE_NOT_FOUND(HttpStatus.NOT_FOUND, "발주서 줄을 찾을 수 없습니다."),
    INVALID_PO_STATUS(HttpStatus.CONFLICT, "현재 발주서 상태에서는 할 수 없는 작업입니다."),
    PO_CONFLICT(HttpStatus.CONFLICT, "다른 사용자가 먼저 변경했습니다. 새로고침 후 다시 시도해 주세요."),
    PACK_CHANGED(HttpStatus.CONFLICT, "묶음 크기가 바뀐 품목이 있습니다. 줄을 지우고 다시 담아 주세요."),
    RECEIPT_EXCEEDS_ORDER(HttpStatus.BAD_REQUEST, "입고 수량이 남은 주문 수량을 넘습니다."),
    RETURN_EXCEEDS_RECEIVED(HttpStatus.BAD_REQUEST, "반품 수량이 반품 가능한 입고 수량을 넘습니다."),

    // 재고 이동
    TRANSFER_NOT_FOUND(HttpStatus.NOT_FOUND, "이동 문서를 찾을 수 없습니다."),
    INVALID_TRANSFER_STATUS(HttpStatus.CONFLICT, "현재 이동 상태에서는 할 수 없는 작업입니다."),
    TRANSFER_CONFLICT(HttpStatus.CONFLICT, "다른 사용자가 먼저 변경했습니다. 새로고침 후 다시 시도해 주세요."),
    SAME_WAREHOUSE_TRANSFER(HttpStatus.BAD_REQUEST, "출발 창고와 도착 창고가 같습니다."),
    RECEIVED_EXCEEDS_SHIPPED(HttpStatus.BAD_REQUEST, "받은 수량이 보낸 수량을 넘습니다."),

    // 6단계 실사·품목 확장
    STOCK_COUNT_NOT_FOUND(HttpStatus.NOT_FOUND, "실사를 찾을 수 없습니다."),
    COUNT_ALREADY_OPEN(HttpStatus.CONFLICT, "이 창고에 진행 중인 실사가 있습니다."),
    INVALID_COUNT_STATUS(HttpStatus.CONFLICT, "현재 실사 상태에서는 할 수 없는 작업입니다."),
    COUNT_LINE_OUTDATED(HttpStatus.CONFLICT, "유통기한 관리 설정이 바뀐 품목이 있습니다. 지우고 다시 세어 주세요."),
    COUNT_CONFLICT(HttpStatus.CONFLICT, "다른 사용자가 먼저 변경했습니다. 새로고침 후 다시 시도해 주세요."),
    DUPLICATE_BARCODE(HttpStatus.CONFLICT, "같은 바코드의 품목이 이미 있습니다."),
    IMPORT_INVALID(HttpStatus.BAD_REQUEST, "파일에 오류가 있는 줄이 있습니다. 미리보기에서 확인해 주세요."),

    // 멱등성
    IDEMPOTENCY_KEY_REQUIRED(HttpStatus.BAD_REQUEST, "Idempotency-Key 헤더(1~100자)가 필요합니다."),
    IDEMPOTENCY_KEY_REUSED(HttpStatus.UNPROCESSABLE_ENTITY, "같은 Idempotency-Key로 다른 요청을 보냈습니다."),

    // 8단계 로트·유통기한
    LOT_NOT_FOUND(HttpStatus.NOT_FOUND, "로트를 찾을 수 없습니다."),
    EXPIRY_REQUIRED(HttpStatus.BAD_REQUEST, "유통기한 관리 품목은 유통기한이 필요합니다."),
    EXPIRED_STOCK_ONLY(HttpStatus.CONFLICT, "유통기한이 지나지 않은 재고가 모자랍니다. 지난 재고는 폐기해 주세요."),
    LOT_TRACKING_LOCKED(HttpStatus.CONFLICT, "재고가 남아 있어 유통기한 관리를 바꿀 수 없습니다.");

    private final HttpStatus status;
    private final String message;
}
