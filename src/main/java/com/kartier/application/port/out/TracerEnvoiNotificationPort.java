package com.kartier.application.port.out;

import com.kartier.application.port.out.CanalNotificationPort.ResultatEnvoi;
import com.kartier.domain.model.notification.CanalNotification;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Trace des envois d'une notification (#39) : une ligne par couple (notification, canal), quelle qu'ait été l'issue.
 *
 * <p>L'envoi se fait en deux temps, et c'est ce qui rend l'escalade <strong>idempotente</strong> :
 * <ol>
 *   <li>{@link #reserver} pose la ligne, dont l'unicité est tenue par la base (V29) et non par une lecture
 *       préalable. Deux instances de l'application qui escaladent la même notification au même instant se départagent
 *       ici : la seconde apprend par {@code false} que la première s'en charge, et <b>n'envoie rien</b> ;</li>
 *   <li>{@link #noterIssue} complète la ligne une fois le fournisseur interrogé.</li>
 * </ol>
 * Réserver avant d'envoyer plutôt que l'inverse : une instance de plus ne provoque aucun doublon, au prix d'un envoi
 * perdu si le processus meurt entre la réservation et l'envoi — la notification reste alors dans la boîte de
 * réception, et la cascade continue de monter (ADR 0018).
 */
public interface TracerEnvoiNotificationPort {

    /**
     * Réserve la tentative de ce canal pour cette notification.
     *
     * @return {@code true} si elle vient d'être réservée, {@code false} si elle l'était déjà : l'appelant n'envoie
     *         alors rien
     */
    boolean reserver(UUID notificationId, CanalNotification canal, LocalDateTime le);

    /** Note l'issue d'une tentative réservée par {@link #reserver}. */
    void noterIssue(UUID notificationId, CanalNotification canal, ResultatEnvoi resultat);
}
