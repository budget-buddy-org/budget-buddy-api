package com.budget.buddy.api.user.me.preferences;

import com.budget.buddy.api.base.crudl.ownable.OwnableEntityRepository;
import java.util.Optional;
import java.util.UUID;

public interface UserPreferencesRepository
    extends OwnableEntityRepository<UserPreferencesEntity, UUID> {

  Optional<UserPreferencesEntity> findByOwnerId(UUID ownerId);
}
