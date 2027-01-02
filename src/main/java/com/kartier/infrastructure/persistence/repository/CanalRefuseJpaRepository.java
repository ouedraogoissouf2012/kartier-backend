package com.kartier.infrastructure.persistence.repository;

import com.kartier.domain.model.notification.CanalNotification;
import com.kartier.infrastructure.persistence.entity.CanalRefuseEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface CanalRefuseJpaRepository extends JpaRepository<CanalRefuseEntity, CanalRefuseEntity.Cle> {

    @Query("SELECT r.cle.canal FROM CanalRefuseEntity r WHERE r.cle.utilisateurId = :utilisateurId")
    List<CanalNotification> canauxRefuses(@Param("utilisateurId") UUID utilisateurId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM CanalRefuseEntity r WHERE r.cle.utilisateurId = :utilisateurId")
    void effacerLesRefus(@Param("utilisateurId") UUID utilisateurId);
}
