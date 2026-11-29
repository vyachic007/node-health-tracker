package by.slava_borisov.nodehealthtracker.service.impl;

import by.slava_borisov.nodehealthtracker.exception.AccessDeniedException;
import by.slava_borisov.nodehealthtracker.exception.InvalidCredentialsException;
import by.slava_borisov.nodehealthtracker.model.entity.User;
import by.slava_borisov.nodehealthtracker.model.enums.UserStatus;
import by.slava_borisov.nodehealthtracker.repository.UserRepository;
import by.slava_borisov.nodehealthtracker.service.CurrentUserService;
import by.slava_borisov.nodehealthtracker.util.Messages;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CurrentUserServiceImpl implements CurrentUserService {

    private final UserRepository userRepository;

    @Override
    public User getCurrentUser() {
        Authentication authentication = SecurityContextHolder
                .getContext()
                .getAuthentication();

        if (authentication == null || !authentication.isAuthenticated()) {
            throw new AccessDeniedException(Messages.ACCESS_DENIED);
        }

        Object principal = authentication.getPrincipal();

        if (!(principal instanceof User user)) {
            throw new AccessDeniedException(Messages.ACCESS_DENIED);
        }
        return user;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public User getCurrentUserForUpdate() {
        User principal = getCurrentUser();

        User user = userRepository.findByIdForUpdate(principal.getId())
                .orElseThrow(() -> new AccessDeniedException(Messages.ACCESS_DENIED));

        if (user.getStatus() == UserStatus.BLOCKED) {
            throw new AccessDeniedException(Messages.USER_BLOCKED);
        }

        if (!user.isEmailVerified()) {
            throw new AccessDeniedException(Messages.EMAIL_NOT_VERIFIED);
        }

        if (!user.getCredentialsChangedAt().equals(principal.getCredentialsChangedAt())) {
            throw new InvalidCredentialsException(Messages.JWT_TOKEN_REVOKED);
        }

        return user;
    }
}
