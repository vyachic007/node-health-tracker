package by.slava_borisov.nodehealthtracker.dto.user;

import by.slava_borisov.nodehealthtracker.validation.BcryptByteLength;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Данные для подтверждения электронной почты")
public record EmailVerificationConfirmRequest(

        @Schema(
                description = "Адрес электронной почты пользователя",
                example = "user@example.com",
                maxLength = 255
        )
        @NotBlank
        @Email
        @Size(max = 255)
        String email,

        @Schema(
                description = "Шестизначный код подтверждения электронной почты",
                example = "123456",
                minLength = 6,
                maxLength = 6
        )
        @NotBlank
        @Pattern(regexp = "[0-9]{6}")
        String code,

        @Schema(
                description = "Пароль зарегистрированного аккаунта",
                format = "password"
        )
        @NotBlank
        @BcryptByteLength
        String password
) {
}
