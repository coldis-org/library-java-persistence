package org.coldis.library.test.persistence.repository;

import org.coldis.library.persistence.repository.PostgresJpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Repository of {@link TestFieldInsertEntity}.
 */
@Repository
@Transactional
public interface TestFieldInsertEntityRepository extends PostgresJpaRepository<TestFieldInsertEntity, TestFieldInsertKey> {

}
