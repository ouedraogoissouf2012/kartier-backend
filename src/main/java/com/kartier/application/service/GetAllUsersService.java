package com.kartier.application.service;

import com.kartier.application.port.in.GetAllUsersUseCase;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.domain.model.User;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class GetAllUsersService implements GetAllUsersUseCase {

    private final LoadUserPort loadUserPort;

    public GetAllUsersService(LoadUserPort loadUserPort) {
        this.loadUserPort = loadUserPort;
    }

    @Override
    public Tranche<User> execute(Pagination pagination) {
        return loadUserPort.findAll(pagination);
    }
}
