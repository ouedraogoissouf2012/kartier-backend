package com.kartier.domain.model.notification;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Canaux qu'un utilisateur refuse (#39). Ce sont les <strong>refus</strong> qui sont conservés, et non les
 * acceptations : un utilisateur qui n'a jamais rien réglé accepte tout — il n'a pas de ligne en base — et un canal
 * ajouté plus tard est accepté sans qu'il ait à revenir dans ses réglages. L'inverse aurait privé tous les comptes
 * existants de chaque nouveau canal.
 *
 * <p>La boîte de réception ne se refuse pas : ce n'est pas un canal d'envoi, c'est là que l'utilisateur retrouve ses
 * notifications. {@link #avec} le refuse, et {@link #accepte} l'ignore même si un refus avait été enregistré par une
 * version antérieure.
 *
 * @param utilisateurId utilisateur concerné
 * @param refuses       canaux refusés ; copiés, jamais modifiables depuis l'extérieur
 */
public record PreferencesNotification(UUID utilisateurId, Set<CanalNotification> refuses) {

    public PreferencesNotification {
        Objects.requireNonNull(utilisateurId, "utilisateurId");
        Objects.requireNonNull(refuses, "refuses");
        EnumSet<CanalNotification> copie = EnumSet.noneOf(CanalNotification.class);
        copie.addAll(refuses);
        refuses = Collections.unmodifiableSet(copie);
    }

    /** Préférences d'un utilisateur qui n'a rien réglé : tous les canaux acceptés ; aucune ligne en base. */
    public static PreferencesNotification parDefaut(UUID utilisateurId) {
        return new PreferencesNotification(utilisateurId, EnumSet.noneOf(CanalNotification.class));
    }

    /** Ce canal peut être utilisé. Toujours vrai pour un canal qui ne se refuse pas. */
    public boolean accepte(CanalNotification canal) {
        Objects.requireNonNull(canal, "canal");
        return !canal.estFacultatif() || !refuses.contains(canal);
    }

    /**
     * Les mêmes préférences, ce canal accepté ou refusé.
     *
     * @throws IllegalArgumentException en refusant un canal qui ne se refuse pas
     */
    public PreferencesNotification avec(CanalNotification canal, boolean accepte) {
        Objects.requireNonNull(canal, "canal");
        if (!accepte && !canal.estFacultatif()) {
            throw new IllegalArgumentException("Le canal « " + canal.libelle() + " » ne se refuse pas");
        }
        EnumSet<CanalNotification> suivants = EnumSet.noneOf(CanalNotification.class);
        suivants.addAll(refuses);
        if (accepte) {
            suivants.remove(canal);
        } else {
            suivants.add(canal);
        }
        return new PreferencesNotification(utilisateurId, suivants);
    }
}
