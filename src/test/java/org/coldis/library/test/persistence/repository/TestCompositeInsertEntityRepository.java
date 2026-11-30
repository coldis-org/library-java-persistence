package org.coldis.library.test.persistence.repository;

import org.coldis.library.persistence.repository.PostgresJpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Repository of {@link TestCompositeInsertEntity}.
 */
@Repository
@Transactional
public interface TestCompositeInsertEntityRepository extends PostgresJpaRepository<TestCompositeInsertEntity, TestCompositeInsertKey> {

}
