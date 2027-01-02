package com.kartier.domain.model.video;

/**
 * États d'une session de consultation vidéo (#40, ADR 0019) : proposée → en cours → terminée, ou refusée.
 *
 * <ul>
 *   <li>{@code PROPOSEE} : un participant de la demande a ouvert la session ; l'autre n'a pas encore répondu. Les
 *       signaux circulent déjà : l'offre WebRTC précède la réponse ;</li>
 *   <li>{@code EN_COURS} : l'autre a rejoint ;</li>
 *   <li>{@code TERMINEE} : l'un des deux a raccroché, ou l'initiateur a retiré sa proposition ;</li>
 *   <li>{@code REFUSEE} : le destinataire a décliné.</li>
 * </ul>
 *
 * <p>Une proposition sans réponse <b>expire</b> après {@link SessionVideo#DELAI_DE_REPONSE} ; l'expiration n'est pas un
 * état enregistré mais se déduit des dates ({@link SessionVideo#expiree}), comme le délai d'une nouvelle demande de
 * badge (#38) : une session expirée n'a rien changé, et un état de plus exigerait une tâche planifiée pour l'écrire.
 *
 * <p>Les {@code switch} exhaustifs obligent à trancher pour tout nouvel état (et à aligner la contrainte
 * {@code ck_session_video_statut} de V30).
 */
public enum StatutSessionVideo {
    PROPOSEE,
    EN_COURS,
    TERMINEE,
    REFUSEE;

    /** Libellé présentable dans un message à l'utilisateur (#28) : « cette session est terminée ». */
    public String libelle() {
        return switch (this) {
            case PROPOSEE -> "proposée";
            case EN_COURS -> "en cours";
            case TERMINEE -> "terminée";
            case REFUSEE -> "refusée";
        };
    }

    /** Le destinataire peut encore rejoindre ou décliner. */
    public boolean attendUneReponse() {
        return this == PROPOSEE;
    }

    /** Les signaux de négociation peuvent circuler entre les deux participants. */
    public boolean laisseCirculerLesSignaux() {
        return switch (this) {
            case PROPOSEE, EN_COURS -> true;
            case TERMINEE, REFUSEE -> false;
        };
    }

    /** La session ne changera plus d'état. Exactement l'inverse de {@link #laisseCirculerLesSignaux()}. */
    public boolean estClos() {
        return !laisseCirculerLesSignaux();
    }
}
