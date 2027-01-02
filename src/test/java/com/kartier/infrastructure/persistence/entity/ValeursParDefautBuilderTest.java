package com.kartier.infrastructure.persistence.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Les valeurs par défaut des entités doivent survivre au builder (#36). Sans {@code @Builder.Default}, Lombok
 * ignore l'initialisateur du champ : {@code actif = true} devient {@code false} dès qu'une entité est construite
 * par {@code builder()} sans fixer ce champ. Lombok n'émet qu'un avertissement, que personne ne lit ; ce test
 * transforme l'avertissement en échec.
 *
 * <p>Aucun appel de production ne dépendait de ces défauts au moment de #36 — {@code ServicePersistenceAdapter}
 * fixe {@code disponible} explicitement — mais rien n'empêchait le prochain de s'y fier.
 */
class ValeursParDefautBuilderTest {

    @Test
    @DisplayName("un utilisateur construit par le builder est actif et non vérifié")
    void utilisateur() {
        UserEntity utilisateur = UserEntity.builder().nom("Awa Koné").email("awa@exemple.test").build();

        assertThat(utilisateur.isActif()).as("actif = true doit survivre au builder").isTrue();
        assertThat(utilisateur.isVerifie()).as("verifie = false").isFalse();
    }

    @Test
    @DisplayName("un service construit par le builder est disponible")
    void serviceOffert() {
        ServiceOffertEntity service = ServiceOffertEntity.builder().titre("Plomberie").build();

        assertThat(service.isDisponible()).as("disponible = true doit survivre au builder").isTrue();
    }

    @Test
    @DisplayName("un message construit par le builder n'est pas lu")
    void message() {
        MessageEntity message = MessageEntity.builder().contenu("Bonjour").build();

        assertThat(message.isLu()).as("lu = false").isFalse();
    }

    @Test
    @DisplayName("les entités qui portaient déjà l'annotation gardent leurs défauts")
    void dejaCorrectes() {
        assertThat(NotificationEntity.builder().titre("Titre").message("Message").build().isLue()).isFalse();
        assertThat(DossierKycEntity.builder().build().isNouveau()).isFalse();
    }
}
