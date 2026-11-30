package org.coldis.library.persistence.repository;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.coldis.library.helper.DateTimeHelper;
import org.springframework.data.jpa.repository.support.JpaEntityInformation;
import org.springframework.data.jpa.repository.support.SimpleJpaRepository;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.LockModeType;

/**
 * Default {@link PostgresJpaRepository} implementation, used as the Spring Data repository base
 * class (see {@code @EnableJpaRepositories(repositoryBaseClass = …)}). Extends
 * {@link SimpleJpaRepository} so every repository keeps the standard CRUD behavior and additionally
 * gets the Postgres locking helpers.
 *
 * <p>The lock-taking methods are explicitly {@code @Transactional} (read-write): {@link
 * SimpleJpaRepository} is annotated {@code @Transactional(readOnly = true)} at the class level, and
 * Postgres refuses {@code SELECT … FOR UPDATE/SHARE} inside a read-only transaction. Propagation is
 * the default {@code REQUIRED}, so they join the caller's transaction — which is what makes the lock
 * meaningful (it is held until the caller commits), and what callers should rely on.
 *
 * @param <T> Entity type.
 * @param <I> Identifier type.
 */
public class PostgresJpaRepositoryImpl<T, I> extends SimpleJpaRepository<T, I> implements PostgresJpaRepository<T, I> {

	/** JPA hint key for the lock timeout (also understood by Hibernate's special values below). */
	private static final String LOCK_TIMEOUT_HINT = "jakarta.persistence.lock.timeout";

	/** Hibernate special lock-timeout value: {@code FOR UPDATE NOWAIT}. */
	private static final int NO_WAIT = 0;

	/** Hibernate special lock-timeout value: {@code FOR UPDATE SKIP LOCKED}. */
	private static final int SKIP_LOCKED = -2;

	/** Entity manager. */
	private final EntityManager entityManager;

	/** Entity information (entity name and id attribute, used to build the generic lease queries). */
	private final JpaEntityInformation<T, ?> entityInformation;

	/** Entity type. */
	private final Class<T> domainClass;

	/**
	 * Most rows one insert-if-missing statement writes. A power of two: statements are cut into
	 * power-of-two row counts, so an entity uses few statement shapes in the query plan cache.
	 */
	private static final int MAX_INSERT_BATCH_ROWS = 512;

	/** Most bind parameters the PostgreSQL JDBC driver accepts in one statement. */
	private static final int MAX_BIND_PARAMETERS = 32767;

	/** How insert-if-missing writes this entity's id and values (built lazily). */
	private volatile InsertMapping insertMapping;

	/**
	 * Default constructor (matches the signature Spring Data uses to instantiate the base class).
	 *
	 * @param entityInformation Entity information.
	 * @param entityManager     Entity manager.
	 */
	public PostgresJpaRepositoryImpl(
			final JpaEntityInformation<T, ?> entityInformation,
			final EntityManager entityManager) {
		super(entityInformation, entityManager);
		this.entityManager = entityManager;
		this.entityInformation = entityInformation;
		this.domainClass = entityInformation.getJavaType();
	}

	/**
	 * @see org.coldis.library.persistence.repository.PostgresJpaRepository#findByIdForRead(java.lang.Object)
	 */
	@Override
	public Optional<T> findByIdForRead(
			final I id) {
		final T entity = this.entityManager.find(this.domainClass, id);
		if (entity != null) {
			this.entityManager.detach(entity);
		}
		return Optional.ofNullable(entity);
	}

	/**
	 * @see org.coldis.library.persistence.repository.PostgresJpaRepository#findByIdForUpdateWait(java.lang.Object)
	 */
	@Override
	@Transactional
	public Optional<T> findByIdForUpdateWait(
			final I id) {
		return Optional.ofNullable(this.entityManager.find(this.domainClass, id, LockModeType.PESSIMISTIC_WRITE));
	}

	/**
	 * @see org.coldis.library.persistence.repository.PostgresJpaRepository#findByIdForUpdateWait(java.lang.Object,
	 *      java.time.Duration)
	 */
	@Override
	@Transactional
	public Optional<T> findByIdForUpdateWait(
			final I id,
			final Duration timeout) {
		this.setLockTimeout(timeout);
		return Optional.ofNullable(this.entityManager.find(this.domainClass, id, LockModeType.PESSIMISTIC_WRITE));
	}

	/**
	 * @see org.coldis.library.persistence.repository.PostgresJpaRepository#findByIdForUpdateSkip(java.lang.Object)
	 */
	@Override
	@Transactional
	public Optional<T> findByIdForUpdateSkip(
			final I id) {
		return Optional.ofNullable(
				this.entityManager.find(this.domainClass, id, LockModeType.PESSIMISTIC_WRITE, Map.of(LOCK_TIMEOUT_HINT, SKIP_LOCKED)));
	}

	/**
	 * @see org.coldis.library.persistence.repository.PostgresJpaRepository#findByIdForUpdateFail(java.lang.Object)
	 */
	@Override
	@Transactional
	public Optional<T> findByIdForUpdateFail(
			final I id) {
		return Optional.ofNullable(
				this.entityManager.find(this.domainClass, id, LockModeType.PESSIMISTIC_WRITE, Map.of(LOCK_TIMEOUT_HINT, NO_WAIT)));
	}

	/**
	 * @see org.coldis.library.persistence.repository.PostgresJpaRepository#findByIdForShare(java.lang.Object)
	 */
	@Override
	@Transactional
	public Optional<T> findByIdForShare(
			final I id) {
		return Optional.ofNullable(this.entityManager.find(this.domainClass, id, LockModeType.PESSIMISTIC_READ));
	}

	/**
	 * @see org.coldis.library.persistence.repository.PostgresJpaRepository#setLockTimeout(java.time.Duration)
	 */
	@Override
	@Transactional
	public void setLockTimeout(
			final Duration timeout) {
		this.setConfig("lock_timeout", timeout);
	}

	/**
	 * @see org.coldis.library.persistence.repository.PostgresJpaRepository#setStatementTimeout(java.time.Duration)
	 */
	@Override
	@Transactional
	public void setStatementTimeout(
			final Duration timeout) {
		this.setConfig("statement_timeout", timeout);
	}

	/**
	 * Sets a transaction-local Postgres GUC to a millisecond duration value.
	 *
	 * <p>The {@code set_config} query is run with {@link FlushModeType#COMMIT} so it does not trigger
	 * a pre-execution auto-flush: otherwise a dirty entity left in the (open-session-in-view) context
	 * would be flushed as an {@code UPDATE} before the timeout is even applied, which can block on a
	 * row lock and time out under load.
	 *
	 * @param name    GUC name.
	 * @param timeout Duration (truncated to milliseconds, floored at 0).
	 */
	private void setConfig(
			final String name,
			final Duration timeout) {
		this.entityManager.createNativeQuery("SELECT set_config(:name, :value, true)")
				.setParameter("name", name)
				.setParameter("value", Long.toString(Math.max(0L, timeout.toMillis())))
				.setFlushMode(FlushModeType.COMMIT)
				.getSingleResult();
	}

	/**
	 * @see org.coldis.library.persistence.repository.PostgresJpaRepository#claimLease(java.lang.Object,
	 *      java.lang.String, java.time.Duration)
	 */
	@Override
	@Transactional
	public boolean claimLease(
			final I id,
			final String leaseAttribute,
			final Duration lease) {
		final String lease0 = this.validatedAttribute(leaseAttribute);
		final LocalDateTime now = DateTimeHelper.getCurrentLocalDateTime();
		final String update = "UPDATE " + this.entityInformation.getEntityName() + " entity SET entity." + lease0 + " = :until WHERE entity."
				+ this.entityInformation.getIdAttribute().getName() + " = :id AND (entity." + lease0 + " IS NULL OR entity." + lease0 + " < :now)";
		return this.entityManager.createQuery(update)
				.setParameter("until", now.plus(lease))
				.setParameter("now", now)
				.setParameter("id", id)
				.executeUpdate() == 1;
	}

	/**
	 * @see org.coldis.library.persistence.repository.PostgresJpaRepository#releaseLease(java.lang.Object,
	 *      java.lang.String)
	 */
	@Override
	@Transactional
	public void releaseLease(
			final I id,
			final String leaseAttribute) {
		final String lease0 = this.validatedAttribute(leaseAttribute);
		final String update = "UPDATE " + this.entityInformation.getEntityName() + " entity SET entity." + lease0 + " = NULL WHERE entity."
				+ this.entityInformation.getIdAttribute().getName() + " = :id";
		this.entityManager.createQuery(update).setParameter("id", id).executeUpdate();
	}

	/**
	 * Whitelists a lease attribute name before it is interpolated into JPQL: returns the canonical
	 * name only if it is a real persistent attribute of this entity, otherwise throws
	 * {@link IllegalArgumentException}. This is what keeps the lease helpers from being a JPQL/SQL
	 * injection vector — an attacker-supplied or mistyped name never reaches the query.
	 *
	 * @param  attribute Candidate attribute name.
	 * @return           The canonical persistent attribute name.
	 */
	private String validatedAttribute(
			final String attribute) {
		return this.entityManager.getMetamodel().entity(this.domainClass).getAttribute(attribute).getName();
	}

	/**
	 * Gets how insert-if-missing writes this entity's id and values (see {@link InsertMapping}),
	 * built once.
	 *
	 * @return The insert mapping.
	 */
	private InsertMapping getInsertMapping() {
		// Two threads may both build it on first use: harmless, the mappings are equal and either is kept.
		if (this.insertMapping == null) {
			this.insertMapping = new InsertMapping(this.entityManager, this.domainClass, this.entityInformation.getEntityName());
		}
		return this.insertMapping;
	}

	/**
	 * Calculates the most rows one insert statement writes: the largest power of two within
	 * {@link #MAX_INSERT_BATCH_ROWS} and within the JDBC limit on bind parameters per statement. Each
	 * row takes a JDBC parameter per id part and per value: Hibernate renders every occurrence of a
	 * named parameter as its own placeholder, so a value shared by the rows still counts once per
	 * row.
	 *
	 * @param  idPartCount Id parts per row.
	 * @param  valueCount  Values per row.
	 * @return             Rows per statement (a power of two, at least one).
	 */
	static int calculateInsertBatchSize(
			final int idPartCount,
			final int valueCount) {
		return Integer.highestOneBit(
				Math.max(1, Math.min(PostgresJpaRepositoryImpl.MAX_INSERT_BATCH_ROWS, PostgresJpaRepositoryImpl.MAX_BIND_PARAMETERS / (idPartCount + valueCount))));
	}

	/**
	 * Calculates how many rows the next statement writes: the largest power of two within both the
	 * rows left and the batch size, so an entity only uses a few statement shapes (at most ten).
	 *
	 * @param  remaining Rows left to insert (at least one).
	 * @param  batchSize Most rows per statement (a power of two).
	 * @return           Rows in the next statement.
	 */
	static int calculateChunkSize(
			final int remaining,
			final int batchSize) {
		return Integer.highestOneBit(Math.min(remaining, batchSize));
	}

	/**
	 * Reads the part values of each distinct id once, rejecting an id with a missing part.
	 *
	 * @param  <K>     Id type.
	 * @param  ids     Ids (none {@code null}).
	 * @param  idParts Id parts of the entity.
	 * @return         The part values of each distinct id, in id part order.
	 */
	static <K> List<Object[]> readIdPartValues(
			final Collection<K> ids,
			final List<InsertMapping.IdPart> idParts) {
		final List<Object[]> rows = new ArrayList<>();
		for (final K id : new LinkedHashSet<>(ids)) {
			final Object[] partValues = new Object[idParts.size()];
			for (int idPartIndex = 0; idPartIndex < idParts.size(); idPartIndex++) {
				partValues[idPartIndex] = idParts.get(idPartIndex).readValue(id);
				if (partValues[idPartIndex] == null) {
					throw new IllegalArgumentException("insertIfMissing got an id with a missing part: " + idParts.get(idPartIndex).attribute().path());
				}
			}
			rows.add(partValues);
		}
		return rows;
	}

	/**
	 * Sorts ids by their part values, compared part by part, so that concurrent batches lock rows in
	 * the same order. More than one id needs comparable parts.
	 *
	 * @param  rows    Part values of each distinct id.
	 * @param  idParts Id parts of the entity (for messages).
	 * @return         The rows, sorted.
	 */
	@SuppressWarnings("unchecked")
	static List<Object[]> sortIdPartValues(
			final List<Object[]> rows,
			final List<InsertMapping.IdPart> idParts) {
		final List<Object[]> sorted = new ArrayList<>(rows);
		if (sorted.size() > 1) {
			for (final Object[] partValues : sorted) {
				for (int idPartIndex = 0; idPartIndex < idParts.size(); idPartIndex++) {
					if (!(partValues[idPartIndex] instanceof Comparable)) {
						throw new IllegalArgumentException("insertAllIfMissing sorts ids by their parts for the lock order, and this part isn't comparable: "
								+ idParts.get(idPartIndex).attribute().path());
					}
				}
			}
			Comparator<Object[]> comparator = (first, second) -> 0;
			for (int idPartIndex = 0; idPartIndex < idParts.size(); idPartIndex++) {
				final int comparedIndex = idPartIndex;
				comparator = comparator.thenComparing(partValues -> (Comparable<Object>) partValues[comparedIndex]);
			}
			sorted.sort(comparator);
		}
		return sorted;
	}

	/**
	 * Inserts the ids that have no row yet, each with the same values, in one multi-row statement.
	 *
	 * @param  mapping Insert mapping.
	 * @param  ids     Part values of each id (at most {@link #calculateInsertBatchSize(int, int)}).
	 * @param  values  Value attributes and their values, in a stable order.
	 * @return         How many rows were inserted.
	 */
	private int insertChunkIfMissing(
			final InsertMapping mapping,
			final List<Object[]> ids,
			final List<Map.Entry<InsertMapping.InsertedAttribute, Object>> values) {
		final List<InsertMapping.IdPart> idParts = mapping.getIdParts();
		// The statement text is built from metamodel names only; ids and values are bound parameters.
		final String idColumns = idParts.stream().map(idPart -> idPart.attribute().path()).collect(Collectors.joining(", "));
		final String columns = Stream
				.concat(idParts.stream().map(idPart -> idPart.attribute().path()), values.stream().map(attributeValue -> attributeValue.getKey().path()))
				.collect(Collectors.joining(", "));
		final String rows = IntStream.range(0, ids.size())
				.mapToObj(rowIndex -> Stream.concat(IntStream.range(0, idParts.size()).mapToObj(idPartIndex -> ":id_" + rowIndex + "_" + idPartIndex),
						IntStream.range(0, values.size()).mapToObj(valueIndex -> ":value_" + valueIndex)).collect(Collectors.joining(", ", "(", ")")))
				.collect(Collectors.joining(", "));
		@SuppressWarnings("unchecked")
		final org.hibernate.query.Query<Object> insert = this.entityManager
				.createQuery("INSERT INTO " + this.entityInformation.getEntityName() + " (" + columns + ") VALUES " + rows + " ON CONFLICT (" + idColumns
						+ ") DO NOTHING")
				.unwrap(org.hibernate.query.Query.class);
		for (int rowIndex = 0; rowIndex < ids.size(); rowIndex++) {
			for (int idPartIndex = 0; idPartIndex < idParts.size(); idPartIndex++) {
				insert.setParameter("id_" + rowIndex + "_" + idPartIndex, ids.get(rowIndex)[idPartIndex], idParts.get(idPartIndex).attribute().type());
			}
		}
		for (int valueIndex = 0; valueIndex < values.size(); valueIndex++) {
			// Typed by the attribute's mapping so its AttributeConverter applies (an untyped Map, for
			// instance, would otherwise be bound as bytea).
			insert.setParameter("value_" + valueIndex, values.get(valueIndex).getValue(), values.get(valueIndex).getKey().type());
		}
		return insert.executeUpdate();
	}

	/**
	 * @see org.coldis.library.persistence.repository.PostgresJpaRepository#insertAllIfMissing(java.util.Collection,
	 *      java.util.Map)
	 */
	@Override
	@Transactional
	public int insertAllIfMissing(
			final Collection<I> ids,
			final Map<String, Object> values) {
		if ((ids == null) || ids.stream().anyMatch(Objects::isNull) || (values == null) || values.keySet().stream().anyMatch(Objects::isNull)) {
			throw new IllegalArgumentException(
					"insertAllIfMissing needs ids without nulls and a values map without null names: " + this.entityInformation.getEntityName());
		}
		int inserted = 0;
		if (!ids.isEmpty()) {
			final InsertMapping mapping = this.getInsertMapping();
			final List<Map.Entry<InsertMapping.InsertedAttribute, Object>> resolvedValues = values.entrySet().stream()
					.sorted(Map.Entry.comparingByKey())
					.map(attributeValue -> new AbstractMap.SimpleImmutableEntry<>(mapping.getValueAttribute(attributeValue.getKey()), attributeValue.getValue()))
					.collect(Collectors.toList());
			final List<Object[]> pending = PostgresJpaRepositoryImpl.sortIdPartValues(PostgresJpaRepositoryImpl.readIdPartValues(ids, mapping.getIdParts()),
					mapping.getIdParts());
			final int batchSize = PostgresJpaRepositoryImpl.calculateInsertBatchSize(mapping.getIdParts().size(), resolvedValues.size());
			int start = 0;
			while (start < pending.size()) {
				final int chunkSize = PostgresJpaRepositoryImpl.calculateChunkSize(pending.size() - start, batchSize);
				inserted += this.insertChunkIfMissing(mapping, pending.subList(start, start + chunkSize), resolvedValues);
				start += chunkSize;
			}
		}
		return inserted;
	}

	/**
	 * @see org.coldis.library.persistence.repository.PostgresJpaRepository#insertIfMissing(java.lang.Object,
	 *      java.util.Map)
	 */
	@Override
	@Transactional
	public boolean insertIfMissing(
			final I id,
			final Map<String, Object> values) {
		if (id == null) {
			throw new IllegalArgumentException("insertIfMissing needs an id: " + this.entityInformation.getEntityName());
		}
		return this.insertAllIfMissing(List.of(id), values) > 0;
	}

	/**
	 * @see org.coldis.library.persistence.repository.PostgresJpaRepository#detach(java.lang.Object)
	 */
	@Override
	public void detach(
			final T entity) {
		this.entityManager.detach(entity);
	}

	/**
	 * @see org.coldis.library.persistence.repository.PostgresJpaRepository#refresh(java.lang.Object)
	 */
	@Override
	@Transactional
	public void refresh(
			final T entity) {
		this.entityManager.refresh(entity);
	}

}
