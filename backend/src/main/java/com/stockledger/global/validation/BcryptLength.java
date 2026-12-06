package com.stockledger.global.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** BCrypt는 72바이트를 넘는 비밀번호를 거부한다. 한글 1자는 UTF-8 3바이트라 글자 수 제한만으로는 부족하다. */
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = BcryptLengthValidator.class)
public @interface BcryptLength {

    String message() default "비밀번호는 UTF-8 기준 72바이트 이하여야 합니다(한글은 24자까지)";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
