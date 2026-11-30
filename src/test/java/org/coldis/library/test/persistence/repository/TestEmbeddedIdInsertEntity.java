package org.coldis.library.test.persistence.repository;

import java.io.Serializable;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;

/**
 * Entity with an {@code @EmbeddedId} composite id, inserted through {@code insertIfMissing}.
 */
@Entity
public class TestEmbeddedIdInsertEntity implements Serializable {

	/** Serial. */
	private static final long serialVersionUID = -6011694930838153532L;

	/** Key. */
	private TestCompositeInsertKey key;

	/** Count. */
	private Long count;

	/**
	 * Default constructor.
	 */
	public TestEmbeddedIdInsertEntity() {
		super();
	}

	/**
	 * Complete constructor.
	 *
	 * @param key   Key.
	 * @param count Count.
	 */
	public TestEmbeddedIdInsertEntity(final TestCompositeInsertKey key, final Long count) {
		super();
		this.key = key;
		this.count = count;
	}

	/**
	 * Gets the key.
	 *
	 * @return The key.
	 */
	@EmbeddedId
	public TestCompositeInsertKey getKey() {
		return this.key;
	}

	/**
	 * Sets the key.
	 *
	 * @param key New key.
	 */
	public void setKey(final TestCompositeInsertKey key) {
		this.key = key;
	}

	/**
	 * Gets the count.
	 *
	 * @return The count.
	 */
	public Long getCount() {
		return this.count;
	}

	/**
	 * Sets the count.
	 *
	 * @param count New count.
	 */
	public void setCount(final Long count) {
		this.count = count;
	}

}
