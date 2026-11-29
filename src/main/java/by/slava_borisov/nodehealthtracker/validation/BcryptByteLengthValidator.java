package by.slava_borisov.nodehealthtracker.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.nio.charset.StandardCharsets;

public class BcryptByteLengthValidator
        implements ConstraintValidator<BcryptByteLength, String> {

    private static final int MAX_PASSWORD_BYTES = 72;

    @Override
    public boolean isValid(
            String value,
            ConstraintValidatorContext context
    ) {
        return value == null
                || value.getBytes(StandardCharsets.UTF_8).length
                <= MAX_PASSWORD_BYTES;
    }
}
