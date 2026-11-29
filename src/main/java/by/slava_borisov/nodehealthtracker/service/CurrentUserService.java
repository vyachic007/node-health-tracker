package by.slava_borisov.nodehealthtracker.service;

import by.slava_borisov.nodehealthtracker.model.entity.User;

public interface CurrentUserService {

    User getCurrentUser();

    User getCurrentUserForUpdate();
}
