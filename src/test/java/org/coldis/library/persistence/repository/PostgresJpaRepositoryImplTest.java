package org.coldis.library.persistence.repository;

import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests of the package-private insert-if-missing arithmetic of {@link PostgresJpaRepositoryImpl}.
 */
public class PostgresJpaRepositoryImplTest {

	@Test
	@DisplayName("the insert batch is the largest power of two within 512 rows and the driver's 32,767 bind parameters")
	public void testCalculateInsertBatchSize() {
		Assertions.assertEquals(512, PostgresJpaRepositoryImpl.calculateInsertBatchSize(1, 5), "a single id uses full batches");
		Assertions.assertEquals(256, PostgresJpaRepositoryImpl.calculateInsertBatchSize(100, 0), "wide ids are bounded by the bind parameters (327, cut to 256)");
		Assertions.assertEquals(64, PostgresJpaRepositoryImpl.calculateInsertBatchSize(100, 20000), "values bound once still count against the limit (127, cut to 64)");
		Assertions.assertEquals(1, PostgresJpaRepositoryImpl.calculateInsertBatchSize(40000, 0), "ids wider than the limit still insert one row");
	}

	@Test
	@DisplayName("each statement writes the largest power of two within the rows left and the batch size")
	public void testCalculateChunkSize() {
		Assertions.assertEquals(512, PostgresJpaRepositoryImpl.calculateChunkSize(1201, 512));
		Assertions.assertEquals(128, PostgresJpaRepositoryImpl.calculateChunkSize(177, 512));
		Assertions.assertEquals(32, PostgresJpaRepositoryImpl.calculateChunkSize(49, 512));
		Assertions.assertEquals(1, PostgresJpaRepositoryImpl.calculateChunkSize(1, 512));
		Assertions.assertEquals(256, PostgresJpaRepositoryImpl.calculateChunkSize(1201, 256));
	}

	@Test
	@DisplayName("ids are de-duplicated and sorted: naturally when comparable, otherwise by their text")
	public void testSortDistinctIds() {
		Assertions.assertEquals(List.of(1L, 2L, 3L), PostgresJpaRepositoryImpl.sortDistinctIds(List.of(3L, 1L, 2L, 3L)));
		final Object first = new Object() {
			@Override
			public String toString() {
				return "a";
			}
		};
		final Object second = new Object() {
			@Override
			public String toString() {
				return "b";
			}
		};
		Assertions.assertEquals(List.of(first, second), PostgresJpaRepositoryImpl.sortDistinctIds(List.of(second, first, second)));
	}

}
