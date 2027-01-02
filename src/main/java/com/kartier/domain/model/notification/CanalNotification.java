package com.kartier.domain.model.notification;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;

/**
 * Canaux par lesquels une notification atteint son destinataire (#39, ADR 0018), dans l'ordre de la cascade.
 *
 * <ul>
 *   <li>{@code IN_APP} : la boîte de réception (V11). Écrite dans la transaction du use case, donc annulée avec lui.
 *       Ce n'est pas un canal d'envoi : c'est là que l'utilisateur retrouve ses notifications. Elle ne se refuse pas
 *       et l'escalade ne passe jamais par elle ;</li>
 *   <li>{@code PUSH} : notification poussée sur l'appareil, tentée dès la validation de la transaction ;</li>
 *   <li>{@code SMS} : après un {@link #PAS_D_ESCALADE} sans que la notification soit ouverte ;</li>
 *   <li>{@code WHATSAPP} : après deux pas (#10).</li>
 * </ul>
 *
 * <p>L'ordre de déclaration <strong>est</strong> l'ordre de la cascade, et les délais croissent avec lui
 * ({@code CanalNotificationTest} en fait une règle) : un canal inséré au mauvais endroit ferait monter la cascade à
 * l'envers. Les {@code switch} exhaustifs obligent à trancher pour tout nouveau canal (et à aligner la contrainte
 * {@code ck_envoi_canal} de V29).
 */
public enum CanalNotification {

    IN_APP(0, false),
    PUSH(0, true),
    SMS(1, true),
    WHATSAPP(2, true);

    /**
     * Pas de la cascade : délai sans ouverture au bout duquel on monte d'un barreau. L'issue #39 le fixe à 30
     * minutes, et tous les délais en dérivent : il n'y a qu'un nombre à changer.
     */
    public static final Duration PAS_D_ESCALADE = Duration.ofMinutes(30);

    /**
     * Au-delà de cette durée après sa création, une notification n'est plus escaladée du tout : elle reste dans la
     * boîte de réception, et c'est tout. Sans cette fenêtre, la mise en service de #39 aurait relancé par SMS et par
     * WhatsApp chaque notification non lue depuis des mois, et un arrêt prolongé de la planification produirait la
     * même salve au redémarrage. Large devant le dernier barreau (deux pas), étroite devant la patience d'un
     * utilisateur (ADR 0018).
     */
    public static final Duration FENETRE_D_ESCALADE = Duration.ofHours(24);

    private final int pas;
    private final boolean facultatif;

    CanalNotification(int pas, boolean facultatif) {
        this.pas = pas;
        this.facultatif = facultatif;
    }

    /** Délai après la création de la notification au bout duquel ce canal est tenté. */
    public Duration delaiApresCreation() {
        return PAS_D_ESCALADE.multipliedBy(pas);
    }

    /** L'utilisateur peut refuser ce canal dans ses préférences. Faux pour la boîte de réception. */
    public boolean estFacultatif() {
        return facultatif;
    }

    /** Ce canal est envoyé par la planification, hors de la transaction du use case. Faux pour la boîte de réception. */
    public boolean estEscalade() {
        return this != IN_APP;
    }

    /** Libellé présentable dans les préférences de l'utilisateur. */
    public String libelle() {
        return switch (this) {
            case IN_APP -> "boîte de réception";
            case PUSH -> "notification push";
            case SMS -> "SMS";
            case WHATSAPP -> "WhatsApp";
        };
    }

    /** Les canaux de la cascade, dans son ordre ; la boîte de réception en est absente. */
    public static List<CanalNotification> escalades() {
        return Arrays.stream(values()).filter(CanalNotification::estEscalade).toList();
    }
}
