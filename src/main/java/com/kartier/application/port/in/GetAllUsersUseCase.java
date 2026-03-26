package com.kartier.application.port.in;

import com.kartier.domain.model.User;
import java.util.List;

public interface GetAllUsersUseCase {
    List<User> execute();
}
