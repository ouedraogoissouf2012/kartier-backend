package com.kartier.web.dto.response;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Rétrocompatibilité de la recherche (#13) : un résultat de recherche garde chaque champ de {@link ServiceOffertResponse}
 * (forme d'avant #13), même nom, même type, même ordre, et n'ajoute ses champs qu'après. Un client qui lisait la réponse
 * d'avant la lit toujours.
 */
class ServiceTrouveResponseTest {

    @Test
    @DisplayName("les champs d'un service offert, à l'identique et en tête ; puis seulement scoreMatching et detailMatching")
    void surensembleDeServiceOffertResponse() {
        List<String> avant = signatures(ServiceOffertResponse.class);
        List<String> apres = signatures(ServiceTrouveResponse.class);

        assertThat(apres.subList(0, avant.size())).isEqualTo(avant);
        assertThat(apres.subList(avant.size(), apres.size())).containsExactly(
            "java.math.BigDecimal scoreMatching",
            "com.kartier.web.dto.response.ServiceTrouveResponse$DetailMatching detailMatching");
    }

    private static List<String> signatures(Class<? extends Record> type) {
        return Arrays.stream(type.getRecordComponents())
            .map(composant -> composant.getGenericType().getTypeName() + " " + composant.getName())
            .toList();
    }
}
