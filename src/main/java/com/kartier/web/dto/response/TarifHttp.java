package com.kartier.web.dto.response;

import com.kartier.domain.vo.Tarif;

/** Tarif d'un service dans les réponses (#33) : un nombre entier de francs CFA, ou {@code null} (prix à discuter). */
public final class TarifHttp {

    private TarifHttp() {
    }

    public static Long francsCfa(Tarif tarif) {
        return tarif == null ? null : tarif.francsCfa();
    }
}
