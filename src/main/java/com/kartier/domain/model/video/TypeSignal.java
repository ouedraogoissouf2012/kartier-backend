package com.kartier.domain.model.video;

/**
 * Types de signaux de négociation WebRTC relayés par l'API (#40). Le serveur ne les interprète pas : il vérifie que
 * le type est connu, que l'émetteur participe et que la session est ouverte, puis transmet le contenu tel quel.
 *
 * <p>Raccrocher n'est pas un signal : c'est une transition de la session
 * ({@code DELETE .../video/{id}}), pour qu'elle soit journalisée.
 */
public enum TypeSignal {

    /** Description de session de l'appelant (SDP offer). */
    OFFRE,

    /** Description de session de l'appelé (SDP answer). */
    REPONSE,

    /** Un candidat de connexion (ICE candidate) ; il y en a plusieurs par appel. */
    CANDIDAT;

    /** Libellé présentable dans un message à l'utilisateur (#28). */
    public String libelle() {
        return switch (this) {
            case OFFRE -> "offre";
            case REPONSE -> "réponse";
            case CANDIDAT -> "candidat de connexion";
        };
    }
}
