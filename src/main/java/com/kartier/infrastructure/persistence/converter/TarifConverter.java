package com.kartier.infrastructure.persistence.converter;

import com.kartier.domain.vo.Tarif;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Colonne {@code services_offerts.tarif} (BIGINT, francs CFA entiers, V27) ↔ {@link Tarif} (#33). {@code NULL} : prix à
 * discuter. La contrainte {@code ck_services_offerts_tarif} garde en base les bornes du domaine : une ligne relue est
 * toujours un tarif valide.
 */
@Converter
public class TarifConverter implements AttributeConverter<Tarif, Long> {

    @Override
    public Long convertToDatabaseColumn(Tarif tarif) {
        return tarif == null ? null : tarif.francsCfa();
    }

    @Override
    public Tarif convertToEntityAttribute(Long francsCfa) {
        return francsCfa == null ? null : new Tarif(francsCfa);
    }
}
