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

	/** Id parts of {@link RenamedId}, read through the getters. */
	private static final List<InsertMapping.IdPart> RENAMED_ID_PARTS = List.of(
			InsertMapping.createIdPart(new InsertMapping.InsertedAttribute("kind", null), RenamedId.class, "kind"),
			InsertMapping.createIdPart(new InsertMapping.InsertedAttribute("recipient", null), RenamedId.class, "recipient"));

	/**
	 * Reads, then sorts, the part values of ids.
	 */
	private static List<List<Object>> sortIds(
			final List<?> ids,
			final List<InsertMapping.IdPart> idParts) {
		return PostgresJpaRepositoryImpl.sortIdPartValues(PostgresJpaRepositoryImpl.readIdPartValues(ids, idParts), idParts).stream().map(List::of).toList();
	}

	@Test
	@DisplayName("ids are de-duplicated and sorted by their parts, read through the getters")
	public void testSortIdPartValues() {
		Assertions.assertEquals(List.of(List.of(1L), List.of(2L), List.of(3L)),
				PostgresJpaRepositoryImplTest.sortIds(List.of(3L, 1L, 2L, 3L), List.of(InsertMapping.createIdPart(new InsertMapping.InsertedAttribute("id", null), null, null))));
		final RenamedId secondKindA = new RenamedId(2, "a");
		Assertions.assertEquals(List.of(List.of(1, "a"), List.of(1, "b"), List.of(2, "a")), PostgresJpaRepositoryImplTest
				.sortIds(List.of(secondKindA, new RenamedId(1, "b"), new RenamedId(1, "a"), secondKindA), PostgresJpaRepositoryImplTest.RENAMED_ID_PARTS));
	}

	@Test
	@DisplayName("an id part is read through its getter when there is one, otherwise through its field")
	public void testCreateIdPartAccessor() {
		Assertions.assertInstanceOf(java.lang.reflect.Method.class, PostgresJpaRepositoryImplTest.RENAMED_ID_PARTS.get(0).accessor());
		final InsertMapping.IdPart fieldPart = InsertMapping.createIdPart(new InsertMapping.InsertedAttribute("kindCode", null), RenamedId.class, "kindCode");
		Assertions.assertInstanceOf(java.lang.reflect.Field.class, fieldPart.accessor());
		Assertions.assertEquals(7, fieldPart.readValue(new RenamedId(7, "a")));
		Assertions.assertThrows(IllegalArgumentException.class,
				() -> InsertMapping.createIdPart(new InsertMapping.InsertedAttribute("unknown", null), RenamedId.class, "unknown"));
	}

	@Test
	@DisplayName("id parts are taken in name order, whatever order the metamodel returns them in")
	public void testSortByName() {
		Assertions.assertEquals(List.of("kind", "party", "recipient"), InsertMapping.sortByName(List.of("recipient", "kind", "party"), name -> name));
	}

	@Test
	@DisplayName("an id with a missing part is rejected, naming the part")
	public void testReadIdPartValuesRejectsMissingPart() {
		final IllegalArgumentException failure = Assertions.assertThrows(IllegalArgumentException.class,
				() -> PostgresJpaRepositoryImpl.readIdPartValues(List.of(new RenamedId(1, "a"), new RenamedId(2, null)), PostgresJpaRepositoryImplTest.RENAMED_ID_PARTS));
		Assertions.assertTrue(failure.getMessage().contains("missing part") && failure.getMessage().contains("recipient"), failure.getMessage());
	}

	@Test
	@DisplayName("a batch of ids whose parts aren't comparable is rejected; a single such id isn't sorted")
	public void testSortIdPartValuesRejectsNonComparableParts() {
		final IllegalArgumentException failure = Assertions.assertThrows(IllegalArgumentException.class, () -> PostgresJpaRepositoryImplTest
				.sortIds(List.of(new RenamedId(1, new Object()), new RenamedId(1, new Object())), PostgresJpaRepositoryImplTest.RENAMED_ID_PARTS));
		Assertions.assertTrue(failure.getMessage().contains("isn't comparable") && failure.getMessage().contains("recipient"), failure.getMessage());
		Assertions.assertEquals(1, PostgresJpaRepositoryImplTest.sortIds(List.of(new RenamedId(1, new Object())), PostgresJpaRepositoryImplTest.RENAMED_ID_PARTS).size());
	}

}
