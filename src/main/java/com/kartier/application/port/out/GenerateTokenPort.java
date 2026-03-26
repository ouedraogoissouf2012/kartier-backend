package com.kartier.application.port.out;

import com.kartier.domain.model.User;

public interface GenerateTokenPort {
    String generateToken(User user);
}
