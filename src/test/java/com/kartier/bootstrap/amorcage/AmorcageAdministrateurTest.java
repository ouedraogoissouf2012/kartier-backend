package com.kartier.bootstrap.amorcage;

import com.kartier.application.port.in.AmorcerAdministrateurUseCase.Command;
import com.kartier.application.port.in.AmorcerAdministrateurUseCase.Resultat;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Déclenchement de l'amorçage administrateur au démarrage, par KARTIER_ADMIN_EMAIL / KARTIER_ADMIN_MOT_DE_PASSE (#23). */
class AmorcageAdministrateurTest {

    private final List<Command> appels = new ArrayList<>();

    private AmorcageAdministrateur amorcage(String email, String motDePasse) {
        return new AmorcageAdministrateur(commande -> {
            appels.add(commande);
            return Resultat.CREE;
        }, email, motDePasse);
    }

    @Test
    @DisplayName("email et mot de passe fournis : le use case est appelé une fois, email nettoyé des espaces")
    void configure() {
        amorcage("  admin@kartier.com ", "Une-phrase-de-passe-longue").run(null);

        assertThat(appels).containsExactly(new Command("admin@kartier.com", "Une-phrase-de-passe-longue"));
    }

    @Test
    @DisplayName("rien de configuré : aucun amorçage, le démarrage continue")
    void nonConfigure() {
        amorcage("", "").run(null);
        amorcage(null, null).run(null);

        assertThat(appels).isEmpty();
    }

    @Test
    @DisplayName("une seule des deux variables : refus de démarrer plutôt qu'un amorçage silencieusement ignoré")
    void configurationIncomplete() {
        assertThatThrownBy(() -> amorcage("admin@kartier.com", "").run(null))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("KARTIER_ADMIN_EMAIL")
            .hasMessageContaining("KARTIER_ADMIN_MOT_DE_PASSE");
        assertThatThrownBy(() -> amorcage(" ", "Une-phrase-de-passe-longue").run(null))
            .isInstanceOf(IllegalStateException.class);

        assertThat(appels).isEmpty();
    }
}
