package com.kartier.web.dto.response;

import com.kartier.domain.model.Evaluation;
import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.StatutRevue;
import com.kartier.domain.model.VueRevue;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Revue en double aveugle d'une demande, vue par le participant authentifié (#7). {@code noteRecue} reste
 * {@code null} tant que la note de l'autre partie n'est pas révélée : rien d'elle ne figure dans la réponse.
 */
public record RevueResponse(
    UUID demandeId,
    ParticipantDemande role,
    StatutRevue statut,
    LocalDateTime echeance,
    NoteResponse noteDonnee,
    NoteResponse noteRecue
) {

    /** Une note, sans les identifiants des personnes : le lecteur sait qui est l'autre participant. */
    public record NoteResponse(int note, String commentaire, LocalDateTime soumiseLe, LocalDateTime reveleeLe) {

        static NoteResponse from(Evaluation evaluation) {
            return evaluation == null ? null : new NoteResponse(
                evaluation.getNote(), evaluation.getCommentaire(), evaluation.getCreatedAt(), evaluation.getRevealedAt());
        }
    }

    public static RevueResponse from(VueRevue vue) {
        return new RevueResponse(vue.demandeId(), vue.role(), vue.statut(), vue.echeance(),
            NoteResponse.from(vue.noteDonnee()), NoteResponse.from(vue.noteRecue()));
    }
}
