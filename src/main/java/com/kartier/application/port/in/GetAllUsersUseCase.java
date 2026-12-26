package com.kartier.application.port.in;

import com.kartier.domain.model.User;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

/** Les comptes de la plateforme (administration), l'inscription la plus récente d'abord, par pages (#32, ADR 0013). */
public interface GetAllUsersUseCase {
    Tranche<User> execute(Pagination pagination);
}
