package com.kartier.application.port.out;

import java.util.UUID;

/** Écriture de l'état de lecture de la boîte de réception in-app. */
public interface MarkNotificationsLuesPort {
    void marquerToutesLues(UUID destinataireId);
}
