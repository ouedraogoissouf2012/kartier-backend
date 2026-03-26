package com.kartier.application.port.out;

import com.kartier.domain.model.Demande;

public interface SaveDemandePort {
    Demande save(Demande demande);
}
