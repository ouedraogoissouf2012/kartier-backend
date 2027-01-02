package com.kartier.web.dto.request;

import com.kartier.domain.model.video.StatutSessionVideo;

/**
 * Réponses qu'un invité peut donner à une proposition de consultation vidéo (#40). Type dédié plutôt que
 * {@link StatutSessionVideo} : PROPOSEE et TERMINEE n'existent pas pour cette API — elles ne viennent pas d'une
 * réponse — ni dans le JSON accepté, ni dans la documentation OpenAPI (même principe que {@link ActionCertification}).
 */
public enum ReponseConsultation {

    /** Rejoindre la consultation : elle passe en cours. */
    REJOINDRE(StatutSessionVideo.EN_COURS),

    /** Décliner : la consultation est close sans avoir eu lieu. */
    DECLINER(StatutSessionVideo.REFUSEE);

    private final StatutSessionVideo statut;

    ReponseConsultation(StatutSessionVideo statut) {
        this.statut = statut;
    }

    public StatutSessionVideo versStatut() {
        return statut;
    }
}
