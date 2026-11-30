package org.coldis.library.test.persistence.repository;

import java.io.Serializable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/**
 * Entity with a {@code NOT NULL} column without a default, which an insert of the id alone must
 * fail on.
 */
@Entity
public class TestRequiredInsertEntity implements Serializable {

	/** Serial. */
	private static final long serialVersionUID = 1L;

	/** Code (assigned id). */
	private String code;

	/** Required counter. */
	private Long counter;

	/**
	 * Gets the code.
	 *
	 * @return The code.
	 */
	@Id
	public String getCode() {
		return this.code;
	}

	/**
	 * Sets the code.
	 *
	 * @param code New code.
	 */
	public void setCode(final String code) {
		this.code = code;
	}

	/**
	 * Gets the counter.
	 *
	 * @return The counter.
	 */
	@Column(nullable = false)
	public Long getCounter() {
		return this.counter;
	}

	/**
	 * Sets the counter.
	 *
	 * @param counter New counter.
	 */
	public void setCounter(final Long counter) {
		this.counter = counter;
	}

}
