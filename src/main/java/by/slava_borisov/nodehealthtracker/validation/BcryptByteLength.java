package by.slava_borisov.nodehealthtracker.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Documented
@Constraint(validatedBy = BcryptByteLengthValidator.class)
@Target({
        ElementType.FIELD,
        ElementType.PARAMETER,
        ElementType.RECORD_COMPONENT
})
@Retention(RetentionPolicy.RUNTIME)
public @interface BcryptByteLength {

    String message() default "Пароль не должен превышать 72 байта в кодировке UTF-8";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
