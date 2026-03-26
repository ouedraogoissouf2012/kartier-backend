package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.QuartierEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface QuartierJpaRepository extends JpaRepository<QuartierEntity, UUID> {}
