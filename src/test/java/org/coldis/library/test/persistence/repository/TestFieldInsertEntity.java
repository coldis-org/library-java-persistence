package org.coldis.library.test.persistence.repository;

import java.io.Serializable;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;

/**
 * Entity with field access and an embedded key without getters, inserted through
 * {@code insertIfMissing}.
 */
@Entity
public class TestFieldInsertEntity implements Serializable {

	/** Serial. */
	private static final long serialVersionUID = 1L;

	/** Key (field access). */
	@EmbeddedId
	private TestFieldInsertKey key;

	/** Count. */
	private Long count;

	/**
	 * Gets the count.
	 *
	 * @return The count.
	 */
	public Long getCount() {
		return this.count;
	}

}
