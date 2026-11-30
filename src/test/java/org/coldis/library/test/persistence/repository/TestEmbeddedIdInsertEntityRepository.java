package org.coldis.library.test.persistence.repository;

import org.coldis.library.persistence.repository.PostgresJpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Repository of {@link TestEmbeddedIdInsertEntity}.
 */
@Repository
@Transactional
public interface TestEmbeddedIdInsertEntityRepository extends PostgresJpaRepository<TestEmbeddedIdInsertEntity, TestCompositeInsertKey> {

}
