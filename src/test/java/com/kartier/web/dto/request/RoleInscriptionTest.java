package com.kartier.web.dto.request;

import com.kartier.domain.model.UserRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class RoleInscriptionTest {

    @Test
    @DisplayName("l'API propose exactement les rôles que le domaine ouvre à l'inscription, ni plus ni moins")
    void correspondExactementAuxRolesOuverts() {
        UserRole[] proposes = Arrays.stream(RoleInscription.values()).map(RoleInscription::versRole).toArray(UserRole[]::new);
        UserRole[] ouverts = Arrays.stream(UserRole.values()).filter(UserRole::estOuvertALInscription).toArray(UserRole[]::new);

        assertThat(proposes).containsExactlyInAnyOrder(ouverts);
        assertThat(proposes).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("chaque valeur de l'API porte le nom du rôle du domaine (contrat JSON inchangé pour les clients)")
    void memeNomQueLeRoleDuDomaine() {
        for (RoleInscription role : RoleInscription.values()) {
            assertThat(role.name()).isEqualTo(role.versRole().name());
        }
    }
}
