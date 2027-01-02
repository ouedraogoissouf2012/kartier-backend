package com.kartier.domain.model.notification;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Ce qu'il faut savoir d'une notification pour décider de la suite de sa cascade (#39) : quand elle a été créée, si
 * elle a été ouverte, quels canaux ont déjà été tentés, et ce que son destinataire accepte.
 *
 * <p>Un canal « tenté » l'est quelle qu'ait été l'issue de la tentative : sans cela, un canal non configuré serait
 * retenté à chaque passage de la planification et bloquerait la montée de la cascade (ADR 0018).
 *
 * @param notificationId notification concernée
 * @param destinataireId destinataire, dont les préférences s'appliquent
 * @param creeeLe        création de la notification, d'où se comptent les délais
 * @param lueLe          ouverture par le destinataire, ou {@code null} : la cascade s'arrête dès qu'elle existe
 * @param canauxTentes   canaux déjà tentés ; copiés
 * @param preferences    préférences du destinataire
 */
public record EtatEscalade(UUID notificationId, UUID destinataireId, LocalDateTime creeeLe, LocalDateTime lueLe,
                           Set<CanalNotification> canauxTentes, PreferencesNotification preferences) {

    public EtatEscalade {
        Objects.requireNonNull(notificationId, "notificationId");
        Objects.requireNonNull(destinataireId, "destinataireId");
        Objects.requireNonNull(creeeLe, "creeeLe");
        Objects.requireNonNull(preferences, "preferences");
        Objects.requireNonNull(canauxTentes, "canauxTentes");
        EnumSet<CanalNotification> copie = EnumSet.noneOf(CanalNotification.class);
        copie.addAll(canauxTentes);
        canauxTentes = Collections.unmodifiableSet(copie);
    }

    /** La notification a été ouverte par son destinataire. */
    public boolean ouverte() {
        return lueLe != null;
    }

    /**
     * Plus rien ne sortira de cette notification : elle est ouverte, ou tous les canaux de la cascade que le
     * destinataire accepte ont été tentés. Une notification dont l'escalade est terminée peut sortir de la file de la
     * planification (ADR 0018).
     */
    public boolean escaladeTerminee() {
        if (ouverte()) {
            return true;
        }
        return CanalNotification.escalades().stream()
            .noneMatch(canal -> preferences.accepte(canal) && !canauxTentes.contains(canal));
    }
}
