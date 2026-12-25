package com.kartier.application.fake;

import com.kartier.application.port.out.LoadEffectifsCohortesPort;
import com.kartier.domain.model.cohorte.EffectifsCohorte;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Effectifs des cohortes fournis tels quels (substitut de {@code EffectifsCohortesPersistenceAdapter}) : le relevé réglé
 * par le test, quelles que soient les bornes. Les règles du relevé (mois d'inscription, rôles, interactions, fenêtres
 * des jalons) sont celles de la requête SQL et de la vue {@code activites_utilisateurs}, vérifiées sur PostgreSQL par
 * {@code EffectifsCohortesPersistenceAdapterIT}. Chaque appel est enregistré, pour vérifier les bornes demandées.
 */
public class InMemoryEffectifsCohortes implements LoadEffectifsCohortesPort {

    /** Un appel reçu : les bornes des inscriptions. */
    public record Appel(LocalDateTime debut, LocalDateTime fin) {
    }

    private final List<Appel> appels = new ArrayList<>();
    private List<EffectifsCohorte> releve = List.of();

    @Override
    public List<EffectifsCohorte> loadInscritsEntre(LocalDateTime debut, LocalDateTime fin) {
        appels.add(new Appel(debut, fin));
        return releve;
    }

    public void releve(List<EffectifsCohorte> releve) {
        this.releve = List.copyOf(Objects.requireNonNull(releve, "releve"));
    }

    public List<Appel> appels() {
        return List.copyOf(appels);
    }
}
