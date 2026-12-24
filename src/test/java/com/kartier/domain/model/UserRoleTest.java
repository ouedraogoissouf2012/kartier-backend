package com.kartier.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

class UserRoleTest {

    @ParameterizedTest
    @EnumSource(value = UserRole.class, names = {"CLIENT", "PRESTATAIRE"})
    @DisplayName("clients et prestataires peuvent créer leur compte eux-mêmes")
    void rolesOuvertsALInscription(UserRole role) {
        assertThat(role.estOuvertALInscription()).isTrue();
    }

    @Test
    @DisplayName("un administrateur ne s'inscrit jamais lui-même (#20)")
    void administrateurFermeALInscription() {
        assertThat(UserRole.ADMIN.estOuvertALInscription()).isFalse();
    }
}
