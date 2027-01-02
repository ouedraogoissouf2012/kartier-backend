package com.kartier.infrastructure.notification;

import com.kartier.application.port.out.CanalNotificationPort;
import com.kartier.domain.model.notification.CanalNotification;
import com.kartier.domain.model.notification.MessageANotifier;
import org.springframework.stereotype.Component;

/**
 * {@link CanalNotificationPort} du canal WhatsApp tant qu'aucun fournisseur n'est intégré (#10) : rien n'est
 * jamais envoyé, la tentative est tout de même tracée, et la cascade monte au barreau suivant au lieu de rester
 * bloquée ici. L'application démarre ainsi sans aucune configuration de notification externe.
 *
 * <p>L'adapter du fournisseur remplacera ce composant ; son contrat est écrit dans {@link CanalNotificationPort},
 * idempotence comprise. Même principe que {@code ReglementSequestreNonConfigure} pour le paiement (#4).
 */
@Component
public class WhatsAppNonConfigure implements CanalNotificationPort {

    static final String RAISON = "aucun fournisseur WhatsApp n'est configuré (#10)";

    @Override
    public CanalNotification canal() {
        return CanalNotification.WHATSAPP;
    }

    @Override
    public CanalNotificationPort.ResultatEnvoi envoyer(MessageANotifier message) {
        return new Indisponible(RAISON);
    }
}
