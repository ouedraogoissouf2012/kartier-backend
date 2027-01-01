package com.kartier.infrastructure.persistence.mapper;

import com.kartier.domain.model.User;
import com.kartier.infrastructure.persistence.entity.UserEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface UserPersistenceMapper {

    @Mapping(target = "id",         source = "id")
    @Mapping(target = "nom",        source = "nom")
    @Mapping(target = "email",      source = "email")
    @Mapping(target = "telephone",  source = "telephone")
    @Mapping(target = "password",   source = "password")
    @Mapping(target = "role",       source = "role")
    @Mapping(target = "photoUrl",   source = "photoUrl")
    @Mapping(target = "quartierId", source = "quartierId")
    @Mapping(target = "actif",      source = "actif")
    @Mapping(target = "verifie",    source = "verifie")
    @Mapping(target = "versionJetons", source = "versionJetons")
    @Mapping(target = "createdAt",  source = "createdAt")
    @Mapping(target = "updatedAt",  source = "updatedAt")
    User toDomain(UserEntity entity);

    UserEntity toEntity(User domain);
}
