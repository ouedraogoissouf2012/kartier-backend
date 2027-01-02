package com.kartier.domain.model.notification;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;

/**
 * Décide du prochain canal de la cascade d'une notification (#39, ADR 0018). Seul endroit où cette règle est écrite :
 * la planification ne fait qu'appliquer sa réponse, et l'API des préférences n'a rien à rejouer.
 *
 * <p>La cascade est <strong>ordonnée</strong> et monte d'un barreau à la fois : un retard de la planification ne
 * saute aucun canal. Elle s'arrête définitivement dès que la notification est ouverte — c'est tout l'objet de
 * l'issue : ne pas relancer quelqu'un qui a déjà lu.
 */
public final class EscaladeNotification {

    private EscaladeNotification() {
    }

    /**
     * Le canal à tenter maintenant, ou vide s'il n'y a rien à faire : notification ouverte, délai du barreau suivant
     * non écoulé, canal refusé par le destinataire, ou cascade épuisée.
     *
     * @param etat       état de la notification et préférences de son destinataire
     * @param maintenant instant de la décision, donné par l'horloge de l'application
     */
    public static Optional<CanalNotification> prochainCanal(EtatEscalade etat, LocalDateTime maintenant) {
        Objects.requireNonNull(etat, "etat");
        Objects.requireNonNull(maintenant, "maintenant");
        if (etat.ouverte() || horsFenetre(etat, maintenant)) {
            return Optional.empty();
        }
        return CanalNotification.escalades().stream()
            .filter(canal -> !etat.canauxTentes().contains(canal))
            .filter(canal -> etat.preferences().accepte(canal))
            .filter(canal -> delaiEcoule(etat, canal, maintenant))
            .findFirst();
    }

    /** Le barreau est dû : sa date d'échéance est atteinte, bornes incluses. */
    private static boolean delaiEcoule(EtatEscalade etat, CanalNotification canal, LocalDateTime maintenant) {
        return !etat.creeeLe().plus(canal.delaiApresCreation()).isAfter(maintenant);
    }

    /**
     * La fenêtre d'escalade est passée : plus rien n'est envoyé, quels que soient les canaux restants. Protège la
     * mise en service et les redémarrages après un arrêt prolongé (voir {@link CanalNotification#FENETRE_D_ESCALADE}).
     */
    public static boolean horsFenetre(EtatEscalade etat, LocalDateTime maintenant) {
        Objects.requireNonNull(etat, "etat");
        Objects.requireNonNull(maintenant, "maintenant");
        return etat.creeeLe().plus(CanalNotification.FENETRE_D_ESCALADE).isBefore(maintenant);
    }
}
