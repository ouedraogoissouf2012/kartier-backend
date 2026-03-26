package com.kartier.application.port.out;

import com.kartier.domain.model.User;

public interface SaveUserPort {
    User save(User user);
}
