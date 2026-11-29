package by.slava_borisov.nodehealthtracker.dto.user;

import by.slava_borisov.nodehealthtracker.validation.BcryptByteLength;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import org.hibernate.validator.constraints.CodePointLength;

@Schema(description = "Данные для изменения пароля текущего пользователя")
public record PasswordChangeRequest(

        @Schema(
                description = "Текущий пароль пользователя",
                example = "CurrentPassword123",
                maxLength = 72,
                format = "password"
        )
        @NotBlank
        @BcryptByteLength
        String currentPassword,

        @Schema(
                description = "Новый пароль пользователя, который должен отличаться от текущего",
                example = "NewPassword456",
                minLength = 8,
                maxLength = 72,
                format = "password"
        )
        @NotBlank
        @CodePointLength(min = 8)
        @BcryptByteLength
        String newPassword
) {
}
