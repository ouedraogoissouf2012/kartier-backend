package com.kartier.application.fake;

import com.kartier.application.port.out.LoadActiviteQuartiersPort;
import com.kartier.domain.model.heatmap.ActiviteQuartiers;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Activité des quartiers fournie telle quelle (substitut de {@code ActiviteQuartiersPersistenceAdapter}) : le relevé
 * réglé par le test, quelle que soit la fenêtre. Les règles d'agrégation (fenêtre, statuts, rattachement géographique,
 * notes révélées) sont celles de la requête SQL, vérifiées sur PostgreSQL par {@code ActiviteQuartiersPersistenceAdapterIT}.
 * Chaque appel est enregistré, pour vérifier la fenêtre demandée par le service.
 */
public class InMemoryActiviteQuartiers implements LoadActiviteQuartiersPort {

    /** Un appel reçu : les bornes de la fenêtre. */
    public record Appel(LocalDateTime debut, LocalDateTime fin) {
    }

    private final List<Appel> appels = new ArrayList<>();
    private ActiviteQuartiers releve = ActiviteQuartiers.AUCUNE;

    @Override
    public ActiviteQuartiers loadEntre(LocalDateTime debut, LocalDateTime fin) {
        appels.add(new Appel(debut, fin));
        return releve;
    }

    public void releve(ActiviteQuartiers releve) {
        this.releve = Objects.requireNonNull(releve, "releve");
    }

    public List<Appel> appels() {
        return List.copyOf(appels);
    }
}
