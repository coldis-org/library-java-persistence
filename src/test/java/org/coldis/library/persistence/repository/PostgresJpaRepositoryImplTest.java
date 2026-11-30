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
		Assertions.assertEquals(256, PostgresJpaRepositoryImpl.calculateInsertBatchSize(1, 100), "values count once per row (324 rows, cut to 256)");
		Assertions.assertTrue((PostgresJpaRepositoryImpl.calculateInsertBatchSize(1, 100) * (1 + 100)) <= 32767,
				"the wide-value batch stays under the bind parameter limit");
		Assertions.assertTrue((PostgresJpaRepositoryImpl.calculateInsertBatchSize(100, 0) * 100) <= 32767, "the wide-id batch stays under the limit");
		Assertions.assertEquals(1, PostgresJpaRepositoryImpl.calculateInsertBatchSize(100, 20000), "ids and values wider than the limit still insert one row");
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

	/**
	 * Id with properties named differently from its fields, no {@code toString} and not comparable.
	 */
	public static final class RenamedId {

		/** Kind. */
		private final Integer kindCode;

		/** Recipient. */
		private final Object recipientValue;

		/**
		 * Constructor.
		 *
		 * @param kind      Kind.
		 * @param recipient Recipient.
		 */
		public RenamedId(final Integer kind, final Object recipient) {
			this.kindCode = kind;
			this.recipientValue = recipient;
		}

		/**
		 * Gets the kind.
		 *
		 * @return The kind.
		 */
		public Integer getKind() {
			return this.kindCode;
		}

		/**
		 * Gets the recipient.
		 *
		 * @return The recipient.
		 */
		public Object getRecipient() {
			return this.recipientValue;
		}

	}

	/** Id parts of {@link RenamedId}. */
	private static final List<InsertMapping.IdPart> RENAMED_ID_PARTS = List.of(new InsertMapping.IdPart(new InsertMapping.InsertedAttribute("kind", null), "kind"),
			new InsertMapping.IdPart(new InsertMapping.InsertedAttribute("recipient", null), "recipient"));

	@Test
	@DisplayName("ids are de-duplicated and sorted by their parts, read through the getters")
	public void testSortDistinctIds() {
		Assertions.assertEquals(List.of(1L, 2L, 3L),
				PostgresJpaRepositoryImpl.sortDistinctIds(List.of(3L, 1L, 2L, 3L), List.of(new InsertMapping.IdPart(new InsertMapping.InsertedAttribute("id", null), null))));
		final RenamedId firstKindB = new RenamedId(1, "b");
		final RenamedId firstKindA = new RenamedId(1, "a");
		final RenamedId secondKindA = new RenamedId(2, "a");
		Assertions.assertEquals(List.of(firstKindA, firstKindB, secondKindA),
				PostgresJpaRepositoryImpl.sortDistinctIds(List.of(secondKindA, firstKindB, firstKindA, secondKindA), PostgresJpaRepositoryImplTest.RENAMED_ID_PARTS));
	}

	@Test
	@DisplayName("id parts are taken in name order, whatever order the metamodel returns them in")
	public void testSortByName() {
		Assertions.assertEquals(List.of("kind", "party", "recipient"), InsertMapping.sortByName(List.of("recipient", "kind", "party"), name -> name));
	}

	@Test
	@DisplayName("an id with a missing part is rejected, naming the part")
	public void testCheckIdPartsPresent() {
		final IllegalArgumentException failure = Assertions.assertThrows(IllegalArgumentException.class,
				() -> PostgresJpaRepositoryImpl.checkIdPartsPresent(List.of(new RenamedId(1, "a"), new RenamedId(2, null)), PostgresJpaRepositoryImplTest.RENAMED_ID_PARTS));
		Assertions.assertTrue(failure.getMessage().contains("missing part") && failure.getMessage().contains("recipient"), failure.getMessage());
		Assertions.assertDoesNotThrow(() -> PostgresJpaRepositoryImpl.checkIdPartsPresent(List.of(new RenamedId(1, "a")), PostgresJpaRepositoryImplTest.RENAMED_ID_PARTS));
	}

	@Test
	@DisplayName("a batch of ids whose parts aren't comparable is rejected; a single such id isn't sorted")
	public void testSortDistinctIdsRejectsNonComparableParts() {
		final RenamedId first = new RenamedId(1, new Object());
		final RenamedId second = new RenamedId(1, new Object());
		final IllegalArgumentException failure = Assertions.assertThrows(IllegalArgumentException.class,
				() -> PostgresJpaRepositoryImpl.sortDistinctIds(List.of(first, second), PostgresJpaRepositoryImplTest.RENAMED_ID_PARTS));
		Assertions.assertTrue(failure.getMessage().contains("recipient"), failure.getMessage());
		Assertions.assertEquals(List.of(first), PostgresJpaRepositoryImpl.sortDistinctIds(List.of(first), PostgresJpaRepositoryImplTest.RENAMED_ID_PARTS));
	}

}
