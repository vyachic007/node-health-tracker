package by.slava_borisov.nodehealthtracker.dto.user;

import by.slava_borisov.nodehealthtracker.validation.BcryptByteLength;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Данные для изменения электронной почты")
public record EmailChangeRequest(

        @Schema(
                description = "Новый адрес электронной почты",
                example = "new.user@example.com",
                maxLength = 255
        )
        @NotBlank
        @Email
        @Size(max = 255)
        String newEmail,

        @Schema(
                description = "Текущий пароль пользователя",
                format = "password"
        )
        @NotBlank
        @BcryptByteLength
        String currentPassword
) {
}
