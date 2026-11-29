package by.slava_borisov.nodehealthtracker.service.impl;

import by.slava_borisov.nodehealthtracker.exception.AccessDeniedException;
import by.slava_borisov.nodehealthtracker.exception.InvalidCredentialsException;
import by.slava_borisov.nodehealthtracker.model.entity.User;
import by.slava_borisov.nodehealthtracker.model.enums.UserStatus;
import by.slava_borisov.nodehealthtracker.repository.UserRepository;
import by.slava_borisov.nodehealthtracker.util.Messages;
import by.slava_borisov.nodehealthtracker.service.CurrentUserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Тесты CurrentUserServiceImpl")
class CurrentUserServiceImplTest {

    private CurrentUserService currentUserService;
    private User mockUser;
    private UserRepository userRepository;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        currentUserService = new CurrentUserServiceImpl(userRepository);

        mockUser = new User();
        mockUser.setId(1L);
        mockUser.setUsername("testuser");
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Получить текущего пользователя - успешно")
    void getCurrentUser_success() {
        SecurityContext securityContext = mock(SecurityContext.class);
        Authentication authentication = mock(Authentication.class);

        when(securityContext.getAuthentication()).thenReturn(authentication);
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn(mockUser);

        SecurityContextHolder.setContext(securityContext);

        User result = currentUserService.getCurrentUser();

        assertNotNull(result);
        assertEquals(1L, result.getId());
        assertEquals("testuser", result.getUsername());
    }

    @Test
    @DisplayName("Получить текущего пользователя - аутентификация отсутствует")
    void getCurrentUser_authenticationNull_throwsException() {
        SecurityContext securityContext = mock(SecurityContext.class);
        when(securityContext.getAuthentication()).thenReturn(null);

        SecurityContextHolder.setContext(securityContext);

        assertThrows(
                AccessDeniedException.class,
                () -> currentUserService.getCurrentUser()
        );
    }

    @Test
    @DisplayName("Получить текущего пользователя - пользователь не аутентифицирован")
    void getCurrentUser_notAuthenticated_throwsException() {
        SecurityContext securityContext = mock(SecurityContext.class);
        Authentication authentication = mock(Authentication.class);

        when(securityContext.getAuthentication()).thenReturn(authentication);
        when(authentication.isAuthenticated()).thenReturn(false);

        SecurityContextHolder.setContext(securityContext);

        assertThrows(
                AccessDeniedException.class,
                () -> currentUserService.getCurrentUser()
        );
    }

    @Test
    @DisplayName("Получить текущего пользователя - принципал не является объектом User")
    void getCurrentUser_principalNotUser_throwsException() {
        SecurityContext securityContext = mock(SecurityContext.class);
        Authentication authentication = mock(Authentication.class);

        when(securityContext.getAuthentication()).thenReturn(authentication);
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("some-string-username");

        SecurityContextHolder.setContext(securityContext);

        assertThrows(
                AccessDeniedException.class,
                () -> currentUserService.getCurrentUser()
        );
    }

    @Test
    @DisplayName("Получение актуального пользователя с блокировкой")
    void getCurrentUserForUpdate_success() {
        User actualUser = prepareAuthenticatedUser();

        when(userRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(actualUser));

        assertSame(
                actualUser,
                currentUserService.getCurrentUserForUpdate()
        );
    }

    @Test
    @DisplayName("Удалённый пользователь не может выполнить операцию")
    void getCurrentUserForUpdate_missingUser_rejected() {
        prepareAuthenticatedUser();

        when(userRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.empty());

        AccessDeniedException exception = assertThrows(
                AccessDeniedException.class,
                () -> currentUserService.getCurrentUserForUpdate()
        );

        assertEquals(Messages.ACCESS_DENIED, exception.getMessage());
    }

    @Test
    @DisplayName("Пользователь, заблокированный после аутентификации, отклоняется")
    void getCurrentUserForUpdate_blockedUser_rejected() {
        User actualUser = prepareAuthenticatedUser();
        actualUser.setStatus(UserStatus.BLOCKED);

        when(userRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(actualUser));

        AccessDeniedException exception = assertThrows(
                AccessDeniedException.class,
                () -> currentUserService.getCurrentUserForUpdate()
        );

        assertEquals(Messages.USER_BLOCKED, exception.getMessage());
    }

    @Test
    @DisplayName("Пользователь с неподтверждённой почтой отклоняется")
    void getCurrentUserForUpdate_unverifiedUser_rejected() {
        User actualUser = prepareAuthenticatedUser();
        actualUser.setEmailVerified(false);

        when(userRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(actualUser));

        AccessDeniedException exception = assertThrows(
                AccessDeniedException.class,
                () -> currentUserService.getCurrentUserForUpdate()
        );

        assertEquals(Messages.EMAIL_NOT_VERIFIED, exception.getMessage());
    }

    @Test
    @DisplayName("Аннулированный JWT отклоняется после получения блокировки")
    void getCurrentUserForUpdate_revokedJwt_rejected() {
        User actualUser = prepareAuthenticatedUser();

        actualUser.setCredentialsChangedAt(
                mockUser.getCredentialsChangedAt().plusSeconds(1)
        );

        when(userRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(actualUser));

        InvalidCredentialsException exception = assertThrows(
                InvalidCredentialsException.class,
                () -> currentUserService.getCurrentUserForUpdate()
        );

        assertEquals(Messages.JWT_TOKEN_REVOKED, exception.getMessage());
    }

    private User prepareAuthenticatedUser() {
        LocalDateTime credentialsChangedAt = LocalDateTime.now();

        mockUser.setStatus(UserStatus.ACTIVE);
        mockUser.setEmailVerified(true);
        mockUser.setCredentialsChangedAt(credentialsChangedAt);

        Authentication authentication = mock(Authentication.class);

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn(mockUser);

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);

        User actualUser = new User();
        actualUser.setId(1L);
        actualUser.setStatus(UserStatus.ACTIVE);
        actualUser.setEmailVerified(true);
        actualUser.setCredentialsChangedAt(credentialsChangedAt);

        return actualUser;
    }
}
