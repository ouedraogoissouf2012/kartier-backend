package com.kartier.application.port.out;

import com.kartier.domain.model.Message;

import java.util.Optional;
import java.util.UUID;

/** Lecture d'un message de chat par son identifiant (#12), quelle que soit sa conversation. */
public interface LoadMessagePort {

    Optional<Message> findMessageById(UUID messageId);
}
