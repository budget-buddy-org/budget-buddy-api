package com.budget.buddy.api.transaction;

import com.budget.buddy.api.base.crudl.ownable.OwnableEntityRepository;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Repository for Transaction entity operations using Spring Data JDBC. Filtered queries with
 * dynamic sort are provided via {@link TransactionPagingRepository}.
 */
public interface TransactionRepository
    extends OwnableEntityRepository<TransactionEntity, UUID>, TransactionPagingRepository {

  @Override
  Page<TransactionEntity> findAllByFilter(TransactionFilter filter, Pageable pageable);
}
