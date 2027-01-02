package com.kartier.application.port.out;

import com.kartier.domain.model.notification.CanalNotification;
import com.kartier.domain.model.notification.MessageANotifier;

/**
 * Port sortant vers un canal de notification externe (#39) : push, SMS, WhatsApp (#10). Une implémentation par canal,
 * chacune déclarant le sien ({@link #canal()}) ; la couche application n'en connaît aucune en particulier.
 *
 * <p>Contrat que l'adapter d'un fournisseur doit tenir :
 * <ul>
 *   <li><b>idempotence</b> : {@link MessageANotifier#notificationId()} est la référence de l'envoi ; transmis deux
 *       fois (deux instances de l'application, ou un envoi accepté dont la trace n'a pas pu être écrite), il n'est
 *       délivré qu'une fois ;</li>
 *   <li>{@link Envoye} signifie que le fournisseur a <b>accepté</b> l'envoi, pas que le destinataire l'a reçu : la
 *       confirmation de remise, si le fournisseur en donne une, reviendra à l'issue de son intégration ;</li>
 *   <li>{@link Indisponible} : rien n'a été envoyé. La tentative est <b>tout de même</b> enregistrée et la cascade
 *       monte au barreau suivant — sans quoi un canal durablement indisponible la bloquerait (ADR 0018).</li>
 * </ul>
 * Sans fournisseur configuré, l'implémentation répond toujours {@link Indisponible}, et l'application démarre sans
 * aucune configuration de notification externe.
 */
public interface CanalNotificationPort {

    /** Le canal que cet adapter dessert. */
    CanalNotification canal();

    ResultatEnvoi envoyer(MessageANotifier message);

    /** Issue d'un envoi. */
    sealed interface ResultatEnvoi permits Envoye, Indisponible {
    }

    /** Envoi accepté par le fournisseur, sous sa {@code reference} (vide s'il n'en donne pas). */
    record Envoye(String reference) implements ResultatEnvoi {
    }

    /** Rien n'a été envoyé, pour la {@code raison} donnée (aucun fournisseur configuré, service indisponible…). */
    record Indisponible(String raison) implements ResultatEnvoi {
    }
}
