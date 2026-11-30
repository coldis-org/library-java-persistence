package org.coldis.library.test.persistence.repository;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import org.coldis.library.persistence.LockBehavior;
import org.coldis.library.persistence.keyvalue.KeyValue;
import org.coldis.library.persistence.keyvalue.KeyValueRepository;
import org.coldis.library.test.SpringTestHelper;
import org.coldis.library.test.StartTestWithContainerExtension;
import org.coldis.library.test.StopTestWithContainerExtension;
import org.coldis.library.test.TestHelper;
import org.coldis.library.test.TestWithContainer;
import org.coldis.library.test.persistence.TestApplication;
import org.coldis.library.test.persistence.keyvalue.TestValue;
import org.coldis.library.test.persistence.model.TestEntity;
import org.coldis.library.test.persistence.model.TestEntityRepository;
import org.coldis.library.test.persistence.model.TestObject;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.GenericContainer;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * Tests the Postgres locking helpers added by {@link org.coldis.library.persistence.repository.PostgresJpaRepository}.
 */
@TestWithContainer
@ExtendWith(StartTestWithContainerExtension.class)
@SpringBootTest(
		webEnvironment = WebEnvironment.RANDOM_PORT,
		classes = TestApplication.class
)
@ExtendWith(StopTestWithContainerExtension.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
public class PostgresJpaRepositoryTest extends SpringTestHelper {

	public static GenericContainer<?> POSTGRES_CONTAINER = TestHelper.createPostgresContainer();

	public static GenericContainer<?> ARTEMIS_CONTAINER = TestHelper.createArtemisContainer();

	/** How long the contention holder keeps the row lock — must outlast the probes below. */
	private static final long HOLD_MS = 2500L;

	@Autowired
	private TestEntityRepository repository;

	@Autowired
	private KeyValueRepository<TestValue> keyValueRepository;

	@Autowired
	private TestInsertEntityRepository insertRepository;

	@Autowired
	private TestRequiredInsertEntityRepository requiredInsertRepository;

	@Autowired
	private TestCompositeInsertEntityRepository compositeInsertRepository;

	@Autowired
	private TestEmbeddedIdInsertEntityRepository embeddedIdInsertRepository;

	@Autowired
	private TestRenamedInsertEntityRepository renamedInsertRepository;

	@Autowired
	private TestFieldInsertEntityRepository fieldInsertRepository;

	@Autowired
	private TestTimestampedInsertEntityRepository timestampedInsertRepository;

	@Autowired
	private TestSecondaryTableInsertEntityRepository secondaryTableInsertRepository;

	@PersistenceContext
	private EntityManager entityManager;

	/** Id of a row saved fresh before each test. */
	private Long entityId;

	@BeforeEach
	public void beforeEach() {
		this.entityId = this.createEntity();
	}

	/**
	 * Saves a fresh entity and returns its id.
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public Long createEntity() {
		return this.repository.save(new TestEntity()).getId();
	}

	/**
	 * @return Whether the entity returned by {@code findByIdForRead} is still managed by the context.
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public boolean isManagedAfterForRead(
			final Long id) {
		final TestEntity entity = this.repository.findByIdForRead(id).orElseThrow();
		return this.entityManager.contains(entity);
	}

	/**
	 * @return Whether the entity returned by plain {@code findById} is managed by the context.
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public boolean isManagedAfterFindById(
			final Long id) {
		final TestEntity entity = this.repository.findById(id).orElseThrow();
		return this.entityManager.contains(entity);
	}

	@Test
	@DisplayName("findByIdForRead returns a detached entity; plain findById returns a managed one")
	public void testFindByIdForReadReturnsDetached() {
		Assertions.assertFalse(this.isManagedAfterForRead(this.entityId), "findByIdForRead must detach its result");
		Assertions.assertTrue(this.isManagedAfterFindById(this.entityId), "plain findById returns a managed entity");
	}

	/**
	 * Holds the row lock ({@code FOR UPDATE}) for {@link #HOLD_MS}, signalling once acquired.
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void lockAndHold(
			final Long id,
			final CountDownLatch acquired,
			final long holdMs) throws InterruptedException {
		this.repository.findByIdForUpdateWait(id);
		acquired.countDown();
		Thread.sleep(holdMs);
	}

	/**
	 * Starts a daemon thread holding the row lock; returns once the lock is held.
	 */
	private Thread startHolder() throws InterruptedException {
		final CountDownLatch acquired = new CountDownLatch(1);
		final Thread holder = new Thread(() -> {
			try {
				this.lockAndHold(this.entityId, acquired, HOLD_MS);
			}
			catch (final InterruptedException exception) {
				Thread.currentThread().interrupt();
			}
		});
		holder.setDaemon(true);
		holder.start();
		Assertions.assertTrue(acquired.await(5, TimeUnit.SECONDS), "holder failed to acquire the lock");
		return holder;
	}

	@Test
	@DisplayName("findByIdForUpdateFail throws immediately when the row is locked")
	public void testFindByIdForUpdateFailThrowsWhenLocked() throws InterruptedException {
		final Thread holder = this.startHolder();
		Assertions.assertThrows(PessimisticLockingFailureException.class, () -> this.repository.findByIdForUpdateFail(this.entityId));
		holder.join();
	}

	@Test
	@DisplayName("findByIdForUpdateSkip returns empty when the row is locked")
	public void testFindByIdForUpdateSkipReturnsEmptyWhenLocked() throws InterruptedException {
		final Thread holder = this.startHolder();
		Assertions.assertTrue(this.repository.findByIdForUpdateSkip(this.entityId).isEmpty());
		holder.join();
	}

	@Test
	@DisplayName("findByIdForUpdateWait(timeout) fails fast, well before the holder releases")
	public void testFindByIdForUpdateWaitTimesOut() throws InterruptedException {
		final Thread holder = this.startHolder();
		final long start = System.currentTimeMillis();
		Assertions.assertThrows(PessimisticLockingFailureException.class,
				() -> this.repository.findByIdForUpdateWait(this.entityId, Duration.ofMillis(200)));
		final long elapsed = System.currentTimeMillis() - start;
		Assertions.assertTrue(elapsed < HOLD_MS, "bounded wait should fail before the holder releases (elapsed=" + elapsed + "ms)");
		holder.join();
	}

	@Test
	@DisplayName("findById(NO_LOCK) returns the row without taking a lock")
	public void testDispatchNoLock() {
		Assertions.assertTrue(this.repository.findById(this.entityId, LockBehavior.NO_LOCK, null).isPresent());
	}

	@Test
	@DisplayName("findById(WAIT_AND_LOCK) returns the row when uncontended")
	public void testDispatchWaitAndLock() {
		Assertions.assertTrue(this.repository.findById(this.entityId, LockBehavior.WAIT_AND_LOCK, Duration.ofSeconds(1)).isPresent());
	}

	@Test
	@DisplayName("findByIdForShare returns the row when uncontended")
	public void testFindByIdForShare() {
		Assertions.assertTrue(this.repository.findByIdForShare(this.entityId).isPresent());
	}

	/**
	 * Runs find-or-create against the key/value table with the given strategy, recording whether the
	 * idempotent insert callback ran.
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public String findOrCreate(
			final String key,
			final AtomicBoolean insertInvoked,
			final boolean insertFirst) {
		final KeyValue<TestValue> result = this.keyValueRepository.findByIdForUpdateOrCreate(key, () -> {
			insertInvoked.set(true);
			this.keyValueRepository.insertIfAbsent(key);
		}, insertFirst);
		return (result == null) ? null : result.getKey();
	}

	@Test
	@DisplayName("findByIdForUpdateOrCreate optimistic (find first) inserts only on a miss")
	public void testFindOrCreateOptimistic() {
		final String key = "post-jpa-optimistic";
		final AtomicBoolean firstInsert = new AtomicBoolean(false);
		Assertions.assertEquals(key, this.findOrCreate(key, firstInsert, false));
		Assertions.assertTrue(firstInsert.get(), "absent row should trigger the idempotent insert");
		final AtomicBoolean secondInsert = new AtomicBoolean(false);
		Assertions.assertEquals(key, this.findOrCreate(key, secondInsert, false));
		Assertions.assertFalse(secondInsert.get(), "present row should not trigger the insert (find first)");
	}

	@Test
	@DisplayName("findByIdForUpdateOrCreate pessimistic (insert first) always issues the idempotent insert")
	public void testFindOrCreatePessimistic() {
		final String key = "post-jpa-pessimistic";
		final AtomicBoolean firstInsert = new AtomicBoolean(false);
		Assertions.assertEquals(key, this.findOrCreate(key, firstInsert, true));
		Assertions.assertTrue(firstInsert.get(), "absent row should be created by the insert-first strategy");
		final AtomicBoolean secondInsert = new AtomicBoolean(false);
		Assertions.assertEquals(key, this.findOrCreate(key, secondInsert, true));
		Assertions.assertTrue(secondInsert.get(), "insert-first always runs the idempotent insert (ON CONFLICT no-op)");
	}

	@Test
	@DisplayName("claimLease grants once, blocks a live second claim, and frees on release")
	public void testClaimLeaseAndRelease() {
		Assertions.assertTrue(this.repository.claimLease(this.entityId, "leasedUntil", Duration.ofMinutes(1)),
				"first claim should win");
		Assertions.assertFalse(this.repository.claimLease(this.entityId, "leasedUntil", Duration.ofMinutes(1)),
				"second claim should fail while the lease is live");
		this.repository.releaseLease(this.entityId, "leasedUntil");
		Assertions.assertTrue(this.repository.claimLease(this.entityId, "leasedUntil", Duration.ofMinutes(1)),
				"claim should win again after release");
	}

	@Test
	@DisplayName("claimLease whitelists the lease attribute against the metamodel (no injection)")
	public void testClaimLeaseRejectsUnknownAttribute() {
		// The metamodel lookup rejects a non-attribute name before any query is built; the repository's
		// persistence-exception translation surfaces it as InvalidDataAccessApiUsageException.
		Assertions.assertThrows(InvalidDataAccessApiUsageException.class,
				() -> this.repository.claimLease(this.entityId, "leasedUntil = NULL OR 1=1", Duration.ofMinutes(1)));
	}

	@Test
	@DisplayName("polling claimLease acquires once the holder's lease expires")
	public void testClaimLeasePollingAcquiresAfterExpiry() {
		// Hold a 1s lease, then poll with a longer one: the poll should win once the short lease lapses.
		Assertions.assertTrue(this.repository.claimLease(this.entityId, "leasedUntil", Duration.ofSeconds(1)));
		Assertions.assertTrue(
				this.repository.claimLease(this.entityId, "leasedUntil", Duration.ofMinutes(1), Duration.ofMillis(200), Duration.ofSeconds(5)),
				"poll should acquire after the 1s lease expires");
	}

	/**
	 * Builds a key unique to this run, so the insert tests don't depend on rows other tests left.
	 */
	private static String createUniqueKey(
			final String prefix) {
		return prefix + "-" + UUID.randomUUID();
	}

	/**
	 * Finds, in the cause chain of a failure, the first cause of the given type.
	 */
	private static <C extends Throwable> C findCause(
			final Throwable failure,
			final Class<C> causeType) {
		Throwable current = failure;
		while ((current != null) && !causeType.isInstance(current)) {
			current = current.getCause();
		}
		return causeType.cast(current);
	}

	/**
	 * Inserts a row if missing in its own transaction.
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public boolean insertIfMissingInNewTransaction(
			final String code,
			final Map<String, Object> values) {
		return this.insertRepository.insertIfMissing(code, values);
	}

	/**
	 * Inserts a row if missing and keeps the transaction open for {@code holdMs}, signalling once the
	 * insert ran.
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public boolean insertIfMissingAndHold(
			final String code,
			final Map<String, Object> values,
			final CountDownLatch inserted,
			final long holdMs) throws InterruptedException {
		final boolean result = this.insertRepository.insertIfMissing(code, values);
		inserted.countDown();
		Thread.sleep(holdMs);
		return result;
	}

	/**
	 * Inserts a batch if missing in its own transaction, waiting for the start signal first and
	 * holding the transaction briefly afterwards (so overlapping batches really overlap).
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public int insertAllIfMissingTogether(
			final List<String> codes,
			final CountDownLatch start) throws InterruptedException {
		start.await();
		final int inserted = this.insertRepository.insertAllIfMissing(codes, Map.of("counter", 1L));
		Thread.sleep(200L);
		return inserted;
	}

	/**
	 * Reads an insert entity in its own transaction.
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public TestInsertEntity findInsertEntity(
			final String code) {
		return this.insertRepository.findByIdForRead(code).orElse(null);
	}

	/**
	 * Finds or inserts under the row lock in its own transaction and returns the counter.
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public Long findOrInsertCounter(
			final String code,
			final Long counter,
			final boolean insertFirst) {
		return this.insertRepository.findByIdForUpdateOrInsert(code, Map.of("counter", counter), insertFirst).getCounter();
	}

	/**
	 * Reads the stored text of the JSONB options of a row.
	 */
	private String findStoredOptions(
			final String code) {
		return (String) this.entityManager.createNativeQuery("SELECT CAST(options AS TEXT) FROM test_insert_entity WHERE code = :code")
				.setParameter("code", code).getSingleResult();
	}

	@Test
	@DisplayName("insertIfMissing(id) inserts a row with only its id")
	public void testInsertIfMissingIdOnly() {
		final String code = PostgresJpaRepositoryTest.createUniqueKey("insert-id-only");
		Assertions.assertTrue(this.insertRepository.insertIfMissing(code));
		final TestInsertEntity stored = this.findInsertEntity(code);
		Assertions.assertNotNull(stored);
		Assertions.assertNull(stored.getCounter(), "nothing but the id is written");
		Assertions.assertFalse(this.insertRepository.insertIfMissing(code), "a second insert finds the row");
	}

	@Test
	@DisplayName("insertIfMissing(id, values) writes the values, a converted Map as JSONB (not bytea), and a second insert leaves them untouched")
	public void testInsertIfMissingWithValues() {
		final String code = PostgresJpaRepositoryTest.createUniqueKey("insert-values");
		final Map<String, Object> values = new HashMap<>();
		values.put("counter", 7L);
		values.put("options", Map.of("channel", "sms"));
		values.put("details.label", "label");
		values.put("details.weight", 3);
		final TestObject attribute = new TestObject();
		attribute.setAttribute2("typable");
		values.put("attribute", attribute);
		Assertions.assertTrue(this.insertIfMissingInNewTransaction(code, values));
		final TestInsertEntity stored = this.findInsertEntity(code);
		Assertions.assertEquals(7L, stored.getCounter());
		Assertions.assertEquals("label", stored.getDetails().getLabel());
		Assertions.assertEquals(3, stored.getDetails().getWeight());
		Assertions.assertEquals("typable", stored.getAttribute().getAttribute2(), "the typable JSON attribute goes through its converter too");
		Assertions.assertEquals("{\"channel\": \"sms\"}", this.findStoredOptions(code),
				"the Map goes through its converter to JSONB, as the attribute's Hibernate type binds it");

		Assertions.assertFalse(this.insertIfMissingInNewTransaction(code, Map.of("counter", 99L, "options", Map.of("channel", "email"))));
		Assertions.assertEquals(7L, this.findInsertEntity(code).getCounter(), "the existing row keeps its values");
		Assertions.assertEquals("{\"channel\": \"sms\"}", this.findStoredOptions(code));
	}

	@Test
	@DisplayName("insertIfMissing from two concurrent transactions inserts once and fails neither")
	public void testInsertIfMissingConcurrently() throws InterruptedException {
		final String code = PostgresJpaRepositoryTest.createUniqueKey("insert-concurrent");
		final CountDownLatch firstInserted = new CountDownLatch(1);
		final AtomicBoolean firstResult = new AtomicBoolean(false);
		final AtomicBoolean firstFailed = new AtomicBoolean(false);
		final Thread first = new Thread(() -> {
			try {
				firstResult.set(this.insertIfMissingAndHold(code, Map.of("counter", 1L), firstInserted, 1500L));
			}
			catch (final InterruptedException exception) {
				Thread.currentThread().interrupt();
			}
			catch (final RuntimeException exception) {
				firstFailed.set(true);
			}
		});
		first.start();
		Assertions.assertTrue(firstInserted.await(5, TimeUnit.SECONDS), "the first insert should run");
		// The first transaction is still open: this insert waits for it, then finds the row.
		final long start = System.currentTimeMillis();
		final boolean secondResult = this.insertIfMissingInNewTransaction(code, Map.of("counter", 2L));
		final long elapsed = System.currentTimeMillis() - start;
		first.join(TimeUnit.SECONDS.toMillis(30));
		Assertions.assertFalse(first.isAlive(), "the first transaction should have finished");
		Assertions.assertFalse(firstFailed.get(), "the first insert must not fail");
		Assertions.assertTrue(firstResult.get(), "the first transaction inserts the row");
		Assertions.assertFalse(secondResult, "the second transaction finds the row and does nothing");
		Assertions.assertTrue(elapsed >= 500L, "the second insert should have waited for the first transaction (elapsed=" + elapsed + "ms)");
		Assertions.assertEquals(1L, this.findInsertEntity(code).getCounter());
	}

	@Test
	@DisplayName("insertAllIfMissing inserts only the missing ids, de-duplicated, and nothing for no ids (the chunk split itself is unit-tested)")
	public void testInsertAllIfMissing() {
		final String prefix = PostgresJpaRepositoryTest.createUniqueKey("insert-all");
		this.insertIfMissingInNewTransaction(prefix + "-existing", Map.of("counter", 5L));
		final List<String> codes = new ArrayList<>();
		codes.add(prefix + "-existing");
		for (int index = 0; index < 1200; index++) {
			codes.add(String.format("%s-%04d", prefix, index));
		}
		codes.add(String.format("%s-%04d", prefix, 7));
		Assertions.assertEquals(1200, this.insertRepository.insertAllIfMissing(codes, Map.of("counter", 1L)), "only the missing, distinct ids count");
		Assertions.assertEquals(5L, this.findInsertEntity(prefix + "-existing").getCounter(), "the existing row keeps its values");
		// 1,201 distinct ids, sorted (the existing one last): chunks of 512, 512, 128, 32, 16 and 1 rows.
		// The rows on each side of the chunk boundaries are there.
		for (final int index : new int[] { 0, 511, 512, 1023, 1024, 1151, 1152, 1183, 1184, 1199 }) {
			Assertions.assertEquals(1L, this.findInsertEntity(String.format("%s-%04d", prefix, index)).getCounter(), "row " + index);
		}
		Assertions.assertEquals(0, this.insertRepository.insertAllIfMissing(codes, Map.of("counter", 2L)), "a repeated batch inserts nothing");

		// A batch with a converted value: every row gets it through the converter, as JSONB.
		final List<String> optionCodes = List.of(prefix + "-options-a", prefix + "-options-b", prefix + "-options-c");
		Assertions.assertEquals(3, this.insertRepository.insertAllIfMissing(optionCodes, Map.of("options", Map.of("channel", "sms"), "counter", 3L)));
		Assertions.assertEquals("{\"channel\": \"sms\"}", this.findStoredOptions(prefix + "-options-a"));
		Assertions.assertEquals("{\"channel\": \"sms\"}", this.findStoredOptions(prefix + "-options-c"));
		Assertions.assertEquals(0, this.insertRepository.insertAllIfMissing(List.of(), Map.of()), "no ids insert nothing");
	}

	@Test
	@DisplayName("overlapping insertAllIfMissing batches in opposite orders don't deadlock")
	public void testInsertAllIfMissingOverlappingBatches() throws InterruptedException {
		final String prefix = PostgresJpaRepositoryTest.createUniqueKey("insert-overlap");
		final List<String> ascending = IntStream.range(0, 300).mapToObj(index -> String.format("%s-%04d", prefix, index)).toList();
		final List<String> descending = new ArrayList<>(ascending.subList(100, 300));
		Collections.reverse(descending);
		descending.addAll(IntStream.range(300, 400).mapToObj(index -> String.format("%s-%04d", prefix, index)).toList());
		final CountDownLatch start = new CountDownLatch(1);
		final AtomicInteger inserted = new AtomicInteger();
		final AtomicBoolean failed = new AtomicBoolean(false);
		final List<Thread> threads = new ArrayList<>();
		for (final List<String> batch : List.of(ascending, descending)) {
			final Thread thread = new Thread(() -> {
				try {
					inserted.addAndGet(this.insertAllIfMissingTogether(batch, start));
				}
				catch (final InterruptedException exception) {
					Thread.currentThread().interrupt();
				}
				catch (final RuntimeException exception) {
					failed.set(true);
				}
			});
			thread.start();
			threads.add(thread);
		}
		start.countDown();
		for (final Thread thread : threads) {
			thread.join(TimeUnit.SECONDS.toMillis(30));
			Assertions.assertFalse(thread.isAlive(), "each batch should have finished");
		}
		// Likely, not certain, to deadlock without the sort (it did in every local run with the sort
		// removed); the deterministic check of the sort is testSortIdPartValues.
		Assertions.assertFalse(failed.get(), "neither batch may fail (a deadlock would abort one)");
		Assertions.assertEquals(400, inserted.get(), "every distinct id is inserted exactly once across both batches");
	}

	@Test
	@DisplayName("insertIfMissing supports @IdClass and @EmbeddedId composite ids")
	public void testInsertIfMissingCompositeIds() {
		final String recipient = PostgresJpaRepositoryTest.createUniqueKey("recipient");
		Assertions.assertTrue(this.compositeInsertRepository.insertIfMissing(new TestCompositeInsertKey(1, recipient), Map.of("count", 3L)));
		Assertions.assertFalse(this.compositeInsertRepository.insertIfMissing(new TestCompositeInsertKey(1, recipient), Map.of("count", 9L)));
		Assertions.assertTrue(this.compositeInsertRepository.insertIfMissing(new TestCompositeInsertKey(2, recipient)), "another kind is another row");
		Assertions.assertEquals(3L, this.compositeInsertRepository.findById(new TestCompositeInsertKey(1, recipient)).orElseThrow().getCount());

		final TestCompositeInsertKey key = new TestCompositeInsertKey(1, PostgresJpaRepositoryTest.createUniqueKey("recipient"));
		Assertions.assertTrue(this.embeddedIdInsertRepository.insertIfMissing(key, Map.of("count", 6L)));
		Assertions.assertFalse(this.embeddedIdInsertRepository.insertIfMissing(key, Map.of("count", 8L)));
		Assertions.assertEquals(6L, this.embeddedIdInsertRepository.findById(key).orElseThrow().getCount());
		Assertions.assertEquals(2,
				this.embeddedIdInsertRepository.insertAllIfMissing(
						List.of(key, new TestCompositeInsertKey(2, key.getRecipient()), new TestCompositeInsertKey(3, key.getRecipient())), Map.of()),
				"a batch of composite ids inserts the missing ones");

		// A field-access key without getters: its parts are read from the fields.
		final String fieldRecipient = PostgresJpaRepositoryTest.createUniqueKey("recipient");
		Assertions.assertTrue(this.fieldInsertRepository.insertIfMissing(new TestFieldInsertKey(2, fieldRecipient), Map.of("count", 4L)));
		Assertions.assertEquals(4L, this.fieldInsertRepository.findById(new TestFieldInsertKey(2, fieldRecipient)).orElseThrow().getCount(),
				"the row is found under the key's field values");
		Assertions.assertEquals(2, this.fieldInsertRepository.insertAllIfMissing(
				List.of(new TestFieldInsertKey(3, fieldRecipient), new TestFieldInsertKey(2, fieldRecipient), new TestFieldInsertKey(1, fieldRecipient)), Map.of("count", 5L)),
				"a batch of field-access keys is sorted by their parts and inserts the missing ones");
		Assertions.assertEquals(5L, this.fieldInsertRepository.findById(new TestFieldInsertKey(1, fieldRecipient)).orElseThrow().getCount());
	}

	@Test
	@DisplayName("ids are read through their getters and batches sorted by their parts, for a key with renamed fields, no toString and not comparable")
	public void testInsertIfMissingRenamedKey() {
		final String recipient = PostgresJpaRepositoryTest.createUniqueKey("recipient");
		Assertions.assertTrue(this.renamedInsertRepository.insertIfMissing(new TestRenamedInsertKey(2, recipient), Map.of("count", 1L)));
		Assertions.assertEquals(1L, this.renamedInsertRepository.findById(new TestRenamedInsertKey(2, recipient)).orElseThrow().getCount());
		Assertions.assertEquals(2, this.renamedInsertRepository.insertAllIfMissing(
				List.of(new TestRenamedInsertKey(3, recipient), new TestRenamedInsertKey(2, recipient), new TestRenamedInsertKey(1, recipient)), Map.of("count", 2L)),
				"the missing keys are inserted, sorted by their parts");
		Assertions.assertEquals(2L, this.renamedInsertRepository.findById(new TestRenamedInsertKey(1, recipient)).orElseThrow().getCount());
		Assertions.assertEquals(1L, this.renamedInsertRepository.findById(new TestRenamedInsertKey(2, recipient)).orElseThrow().getCount());
	}

	@Test
	@DisplayName("insertIfMissing rejects value names that aren't writable basic attributes, naming them")
	public void testInsertIfMissingRejectsInvalidValueNames() {
		final String code = PostgresJpaRepositoryTest.createUniqueKey("insert-invalid");
		final Map<String, String> messagesByName = Map.of("unknown", "unknown attribute", "code", "id", "tags", "collection", "parent", "association",
				"details", "embedded", "details.unknown", "unknown attribute", "counter = 1; --", "unknown attribute");
		Assertions.assertAll(messagesByName.entrySet().stream().map(nameAndMessage -> (Executable) () -> {
			final Throwable failure = Assertions.assertThrows(Throwable.class,
					() -> this.insertRepository.insertIfMissing(code, Map.of(nameAndMessage.getKey(), 1L)), nameAndMessage.getKey());
			final IllegalArgumentException cause = PostgresJpaRepositoryTest.findCause(failure, IllegalArgumentException.class);
			Assertions.assertNotNull(cause, nameAndMessage.getKey() + ": expected a rejection, got " + failure);
			Assertions.assertTrue(cause.getMessage().contains(nameAndMessage.getValue()) && cause.getMessage().contains(nameAndMessage.getKey()),
					nameAndMessage.getKey() + ": " + cause.getMessage());
		}));
		Assertions.assertNull(this.findInsertEntity(code), "nothing is inserted");
		final Map<String, Object> nullName = new HashMap<>();
		nullName.put(null, 1L);
		final IllegalArgumentException nullNameFailure = PostgresJpaRepositoryTest
				.findCause(Assertions.assertThrows(Throwable.class, () -> this.insertRepository.insertIfMissing(code, nullName)), IllegalArgumentException.class);
		Assertions.assertNotNull(nullNameFailure, "a null value name is rejected");
		Assertions.assertTrue(nullNameFailure.getMessage().contains("null names"), nullNameFailure.getMessage());
		final IllegalArgumentException missingPartFailure = PostgresJpaRepositoryTest.findCause(Assertions.assertThrows(Throwable.class,
				() -> this.compositeInsertRepository.insertIfMissing(new TestCompositeInsertKey(1, null))), IllegalArgumentException.class);
		Assertions.assertNotNull(missingPartFailure, "an id with a missing part is rejected");
		Assertions.assertTrue(missingPartFailure.getMessage().contains("missing part"), missingPartFailure.getMessage());
	}

	@Test
	@DisplayName("insertIfMissing rejects id parts given as values, for @IdClass and @EmbeddedId ids")
	public void testInsertIfMissingRejectsCompositeIdPartValues() {
		final String recipient = PostgresJpaRepositoryTest.createUniqueKey("recipient");
		final Map<String, Executable> insertsByAttribute = Map.of("kind",
				() -> this.compositeInsertRepository.insertIfMissing(new TestCompositeInsertKey(1, recipient), Map.of("kind", 2)), "key.kind",
				() -> this.embeddedIdInsertRepository.insertIfMissing(new TestCompositeInsertKey(1, recipient), Map.of("key.kind", 2)));
		Assertions.assertAll(insertsByAttribute.entrySet().stream().map(attributeAndInsert -> (Executable) () -> {
			final IllegalArgumentException failure = PostgresJpaRepositoryTest
					.findCause(Assertions.assertThrows(Throwable.class, attributeAndInsert.getValue()), IllegalArgumentException.class);
			Assertions.assertNotNull(failure, attributeAndInsert.getKey() + ": expected a rejection");
			Assertions.assertTrue(failure.getMessage().contains("id") && failure.getMessage().contains(attributeAndInsert.getKey()),
					attributeAndInsert.getKey() + ": " + failure.getMessage());
		}));
	}

	@Test
	@DisplayName("insertIfMissing leaves a NOT NULL column it isn't given to the database, which fails loudly")
	public void testInsertIfMissingFailsOnOmittedNotNullColumn() {
		final String code = PostgresJpaRepositoryTest.createUniqueKey("insert-required");
		Assertions.assertThrows(DataIntegrityViolationException.class, () -> this.requiredInsertRepository.insertIfMissing(code));
		Assertions.assertTrue(this.requiredInsertRepository.insertIfMissing(code, Map.of("counter", 1L)), "with the column given, it inserts");
	}

	@Test
	@DisplayName("findByIdForUpdateOrInsert inserts a missing row and returns an existing one unchanged, finding or inserting first")
	public void testFindByIdForUpdateOrInsert() {
		final String findFirst = PostgresJpaRepositoryTest.createUniqueKey("find-or-insert");
		Assertions.assertEquals(4L, this.findOrInsertCounter(findFirst, 4L, false), "a missing row is inserted");
		Assertions.assertEquals(4L, this.findOrInsertCounter(findFirst, 40L, false), "an existing row is returned unchanged");
		final String insertFirst = PostgresJpaRepositoryTest.createUniqueKey("insert-first");
		Assertions.assertEquals(5L, this.findOrInsertCounter(insertFirst, 5L, true), "a missing row is inserted");
		Assertions.assertEquals(5L, this.findOrInsertCounter(insertFirst, 50L, true), "an existing row is returned unchanged");
	}

	/**
	 * In one transaction: finds or inserts the row, fills an attribute that wasn't among the values
	 * and saves it.
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void findOrInsertFillAndSave(
			final String code,
			final LocalDateTime insertedAt) {
		final TestTimestampedInsertEntity entity = this.timestampedInsertRepository.findByIdForUpdateOrInsert(code,
				Map.of("createdAt", insertedAt, "updatedAt", insertedAt));
		Assertions.assertNull(entity.getPreUpdateCount(), "no hook ran on the insert");
		entity.setLabel("filled");
		this.timestampedInsertRepository.saveAndFlush(entity);
	}

	@Test
	@DisplayName("the hooks run on the locked save that follows the insert, not on the insert: listener times and @PreUpdate")
	public void testFindByIdForUpdateOrInsertThenSaveRunsHooks() {
		final String code = PostgresJpaRepositoryTest.createUniqueKey("insert-then-save");
		final LocalDateTime insertedAt = LocalDateTime.of(2020, 1, 2, 3, 4, 5);
		this.findOrInsertFillAndSave(code, insertedAt);
		final TestTimestampedInsertEntity stored = this.timestampedInsertRepository.findByIdForRead(code).orElseThrow();
		Assertions.assertEquals("filled", stored.getLabel());
		Assertions.assertEquals(1, stored.getPreUpdateCount(), "@PreUpdate ran once, on the save");
		Assertions.assertEquals(insertedAt, stored.getCreatedAt(), "the creation time given to the insert is kept");
		Assertions.assertTrue(stored.getUpdatedAt().isAfter(insertedAt), "the timestamp listener set the update time on the save");
	}

	@Test
	@DisplayName("insertIfMissing rejects entities spanning more than one table")
	public void testInsertIfMissingRejectsSecondaryTable() {
		final IllegalArgumentException failure = PostgresJpaRepositoryTest.findCause(Assertions.assertThrows(Throwable.class,
				() -> this.secondaryTableInsertRepository.insertIfMissing(PostgresJpaRepositoryTest.createUniqueKey("secondary-table"))),
				IllegalArgumentException.class);
		Assertions.assertNotNull(failure, "an entity with a secondary table is rejected");
		Assertions.assertTrue(failure.getMessage().contains("more than one table"), failure.getMessage());
	}

	@Test
	@DisplayName("findByIdForUpdateOrInsert from two concurrent transactions returns the same row, finding or inserting first")
	public void testFindByIdForUpdateOrInsertConcurrently() throws InterruptedException {
		for (final boolean insertFirst : new boolean[] { false, true }) {
			final String code = PostgresJpaRepositoryTest.createUniqueKey("find-or-insert-concurrent-" + insertFirst);
			final CountDownLatch start = new CountDownLatch(1);
			final List<Long> counters = new CopyOnWriteArrayList<>();
			final AtomicBoolean failed = new AtomicBoolean(false);
			final List<Thread> threads = new ArrayList<>();
			for (final long counter : new long[] { 1L, 2L }) {
				final Thread thread = new Thread(() -> {
					try {
						start.await();
						counters.add(this.findOrInsertCounter(code, counter, insertFirst));
					}
					catch (final InterruptedException exception) {
						Thread.currentThread().interrupt();
					}
					catch (final RuntimeException exception) {
						failed.set(true);
					}
				});
				thread.start();
				threads.add(thread);
			}
			start.countDown();
			for (final Thread thread : threads) {
				thread.join(TimeUnit.SECONDS.toMillis(30));
				Assertions.assertFalse(thread.isAlive(), "each transaction should have finished");
			}
			Assertions.assertFalse(failed.get(), "neither transaction may fail (insertFirst=" + insertFirst + ")");
			Assertions.assertEquals(2, counters.size());
			Assertions.assertEquals(counters.get(0), counters.get(1), "both get the same row (insertFirst=" + insertFirst + ")");
			Assertions.assertEquals(counters.get(0), this.findInsertEntity(code).getCounter(), "exactly that row is stored");
		}
	}

	@Test
	@DisplayName("polling claimLease gives up after maxWait when the lease stays held")
	public void testClaimLeasePollingTimesOut() {
		Assertions.assertTrue(this.repository.claimLease(this.entityId, "leasedUntil", Duration.ofMinutes(1)));
		final long start = System.currentTimeMillis();
		Assertions.assertFalse(
				this.repository.claimLease(this.entityId, "leasedUntil", Duration.ofMinutes(1), Duration.ofMillis(200), Duration.ofSeconds(1)),
				"poll should give up while the lease stays live");
		Assertions.assertTrue(System.currentTimeMillis() - start >= 1000L, "should have polled until maxWait");
	}

}
