package com.kartier.application.port.out;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Écriture de l'état de lecture de la boîte de réception in-app.
 *
 * <p>La date d'ouverture accompagne le marquage depuis #39 : c'est elle qui arrête la cascade push → SMS → WhatsApp,
 * et elle vient de l'horloge de l'application, non de {@code NOW()} — la réponse HTTP et la ligne relue portent la
 * même valeur.
 */
public interface MarkNotificationsLuesPort {

    /** Marque lues toutes les notifications non lues de cet utilisateur, ouvertes à {@code le}. */
    void marquerToutesLues(UUID destinataireId, LocalDateTime le);
}
