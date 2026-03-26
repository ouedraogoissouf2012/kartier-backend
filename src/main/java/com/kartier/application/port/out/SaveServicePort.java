package com.kartier.application.port.out;

import com.kartier.domain.model.ServiceOffert;

public interface SaveServicePort {
    ServiceOffert save(ServiceOffert service);
}
