package com.kartier.application.fake;

import com.kartier.application.port.out.ReglementSequestrePort;
import com.kartier.domain.model.sequestre.OrdreReglement;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Implémentation de test de {@link ReglementSequestrePort} (substitut du futur adapter du prestataire de paiement, #4) :
 * enregistre les ordres reçus et répond ce que le test lui a fixé ({@link ReglementSequestrePort.Indisponible} par
 * défaut, comme sans prestataire configuré).
 */
public class RecordingReglementSequestre implements ReglementSequestrePort {

    private final List<OrdreReglement> ordres = new ArrayList<>();
    private ResultatTransmission reponse = new Indisponible("aucun prestataire de paiement de test");

    @Override
    public ResultatTransmission transmettre(OrdreReglement ordre) {
        ordres.add(Objects.requireNonNull(ordre, "ordre"));
        return reponse;
    }

    /** Réponse des transmissions suivantes. */
    public void repondre(ResultatTransmission reponse) {
        this.reponse = Objects.requireNonNull(reponse, "reponse");
    }

    /** Ordres reçus, dans l'ordre d'appel. */
    public List<OrdreReglement> ordres() {
        return List.copyOf(ordres);
    }
}
