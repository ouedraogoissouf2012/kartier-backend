package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LoadEffectifsCohortesPort;
import com.kartier.domain.model.UserRole;
import com.kartier.domain.model.cohorte.EffectifsCohorte;
import com.kartier.domain.model.cohorte.JalonRetention;
import com.kartier.infrastructure.persistence.repository.CohortesJpaRepository;
import com.kartier.infrastructure.persistence.repository.CohortesJpaRepository.LigneCohorte;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static com.kartier.domain.model.cohorte.JalonRetention.J30;
import static com.kartier.domain.model.cohorte.JalonRetention.J60;
import static com.kartier.domain.model.cohorte.JalonRetention.J90;

/**
 * Effectifs des cohortes (#17) : une requête d'agrégation ({@link CohortesJpaRepository#releverInscritsEntre}), sans
 * charger aucune entité. Les fenêtres des jalons et les rôles qui forment des cohortes viennent du domaine
 * ({@link JalonRetention}, {@link UserRole#estOuvertALInscription()}) : la requête n'en écrit aucun. Un jalon ajouté au
 * domaine sans colonne dans la requête est refusé dès la première ligne ({@link EffectifsCohorte} exige chaque jalon).
 */
@Component
@RequiredArgsConstructor
public class EffectifsCohortesPersistenceAdapter implements LoadEffectifsCohortesPort {

    private static final List<String> ROLES_DES_COHORTES = Arrays.stream(UserRole.values())
        .filter(UserRole::estOuvertALInscription)
        .map(UserRole::name)
        .toList();

    private final CohortesJpaRepository cohortesJpaRepository;

    @Override
    public List<EffectifsCohorte> loadInscritsEntre(LocalDateTime debut, LocalDateTime fin) {
        return cohortesJpaRepository.releverInscritsEntre(debut, fin, ROLES_DES_COHORTES,
                J30.debutFenetreJours(), J30.finFenetreJours(),
                J60.debutFenetreJours(), J60.finFenetreJours(),
                J90.debutFenetreJours(), J90.finFenetreJours())
            .stream()
            .map(EffectifsCohortesPersistenceAdapter::effectifs)
            .toList();
    }

    private static EffectifsCohorte effectifs(LigneCohorte ligne) {
        Map<JalonRetention, Long> actifs = new EnumMap<>(JalonRetention.class);
        actifs.put(J30, ligne.getActifsJ30());
        actifs.put(J60, ligne.getActifsJ60());
        actifs.put(J90, ligne.getActifsJ90());
        return new EffectifsCohorte(YearMonth.of(ligne.getAnnee(), ligne.getMois()), UserRole.valueOf(ligne.getRole()),
            ligne.getInscrits(), actifs);
    }
}
