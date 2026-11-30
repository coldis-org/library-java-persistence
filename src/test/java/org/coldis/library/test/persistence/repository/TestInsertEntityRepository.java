package org.coldis.library.test.persistence.repository;

import org.coldis.library.persistence.repository.PostgresJpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Repository of {@link TestInsertEntity}.
 */
@Repository
@Transactional
public interface TestInsertEntityRepository extends PostgresJpaRepository<TestInsertEntity, String> {

}
