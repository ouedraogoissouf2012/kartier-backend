package com.kartier.domain.exception;

/**
 * Réponse à une proposition de consultation vidéo refusée par le domaine (#40), traduite en 400.
 *
 * <p>Le cas ne vient normalement pas de l'API : {@code ReponseConsultation} n'offre que « rejoindre » et
 * « décliner ». Le domaine le contrôle quand même, parce qu'il ne dépend pas du web et qu'un second appelant — une
 * tâche, un test, un futur contrôleur — n'a pas cette restriction.
 */
public final class ReponseSessionVideoInvalideException extends SaisieInvalideException {

    private ReponseSessionVideoInvalideException(String message) {
        super(CodeRefus.REPONSE_SESSION_VIDEO_INVALIDE, message);
    }

    /** Le destinataire d'une proposition la rejoint ou la décline : rien d'autre. */
    public static ReponseSessionVideoInvalideException cibleAttendue() {
        return new ReponseSessionVideoInvalideException(
            "Réponse invalide : rejoindre ou décliner la consultation attendu");
    }
}
