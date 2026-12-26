package com.kartier.domain.model.cohorte;

import com.kartier.domain.model.UserRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Effectifs relevés pour un mois d'inscription et un rôle (#17) : inscrits, et actifs à chaque jalon. */
class EffectifsCohorteTest {

    private static final YearMonth MOIS = YearMonth.of(2026, 3);

    @Test
    @DisplayName("inscrits et actifs par jalon, lus tels quels ; la carte reçue n'est pas partagée")
    void lecture() {
        Map<JalonRetention, Long> actifs = new EnumMap<>(Map.of(JalonRetention.J30, 4L, JalonRetention.J60, 2L, JalonRetention.J90, 1L));
        EffectifsCohorte effectifs = new EffectifsCohorte(MOIS, UserRole.CLIENT, 10, actifs);
        actifs.put(JalonRetention.J30, 9L);

        assertThat(effectifs.actifs(JalonRetention.J30)).isEqualTo(4);
        assertThat(effectifs.actifs(JalonRetention.J60)).isEqualTo(2);
        assertThat(effectifs.actifs(JalonRetention.J90)).isEqualTo(1);
        assertThatThrownBy(() -> effectifs.actifs().put(JalonRetention.J30, 0L)).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("aucun inscrit : zéro partout")
    void aucun() {
        EffectifsCohorte aucun = EffectifsCohorte.aucun(MOIS, UserRole.PRESTATAIRE);

        assertThat(aucun.inscrits()).isZero();
        assertThat(aucun.role()).isEqualTo(UserRole.PRESTATAIRE);
        assertThat(aucun.mois()).isEqualTo(MOIS);
        for (JalonRetention jalon : JalonRetention.values()) {
            assertThat(aucun.actifs(jalon)).isZero();
        }
    }

    @Test
    @DisplayName("un administrateur n'appartient à aucune cohorte : refusé")
    void administrateur() {
        assertThatThrownBy(() -> EffectifsCohorte.aucun(MOIS, UserRole.ADMIN)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("un jalon manquant, des actifs négatifs ou plus nombreux que les inscrits, des inscrits négatifs : refusés")
    void incoherents() {
        Map<JalonRetention, Long> sansJ90 = Map.of(JalonRetention.J30, 1L, JalonRetention.J60, 1L);
        assertThatThrownBy(() -> new EffectifsCohorte(MOIS, UserRole.CLIENT, 2, sansJ90))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new EffectifsCohorte(MOIS, UserRole.CLIENT, 2, actifs(3, 0, 0)))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new EffectifsCohorte(MOIS, UserRole.CLIENT, 2, actifs(0, 0, -1)))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new EffectifsCohorte(MOIS, UserRole.CLIENT, -1, actifs(0, 0, 0)))
            .isInstanceOf(IllegalArgumentException.class);
        Map<JalonRetention, Long> avecNull = new HashMap<>(actifs(0, 0, 0));
        avecNull.put(JalonRetention.J60, null);
        assertThatThrownBy(() -> new EffectifsCohorte(MOIS, UserRole.CLIENT, 2, avecNull))
            .isInstanceOf(NullPointerException.class);
        assertThat(new EffectifsCohorte(MOIS, UserRole.CLIENT, 2, actifs(2, 2, 2)).inscrits()).isEqualTo(2);
    }

    @Test
    @DisplayName("mois, rôle ou actifs absents : refusés")
    void absents() {
        assertThatThrownBy(() -> new EffectifsCohorte(null, UserRole.CLIENT, 0, actifs(0, 0, 0))).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new EffectifsCohorte(MOIS, null, 0, actifs(0, 0, 0))).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new EffectifsCohorte(MOIS, UserRole.CLIENT, 0, null)).isInstanceOf(NullPointerException.class);
    }

    static Map<JalonRetention, Long> actifs(long j30, long j60, long j90) {
        return Map.of(JalonRetention.J30, j30, JalonRetention.J60, j60, JalonRetention.J90, j90);
    }
}
