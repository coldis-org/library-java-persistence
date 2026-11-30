package org.coldis.library.test.persistence.repository;

import org.coldis.library.persistence.model.AbstractTimestampableEntity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;

/**
 * Timestamped entity (the timestamp listener sets its times) with its own {@code @PreUpdate}
 * callback: shows that the hooks run on the save that follows an insert-if-missing, not on the
 * insert.
 */
@Entity
public class TestTimestampedInsertEntity extends AbstractTimestampableEntity {

	/** Serial. */
	private static final long serialVersionUID = 1L;

	/** Code (assigned id). */
	private String code;

	/** Label (filled after the insert). */
	private String label;

	/** How many times {@code @PreUpdate} ran. */
	private Integer preUpdateCount;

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
	 * Gets the label.
	 *
	 * @return The label.
	 */
	public String getLabel() {
		return this.label;
	}

	/**
	 * Sets the label.
	 *
	 * @param label New label.
	 */
	public void setLabel(final String label) {
		this.label = label;
	}

	/**
	 * Gets how many times {@code @PreUpdate} ran.
	 *
	 * @return The count.
	 */
	public Integer getPreUpdateCount() {
		return this.preUpdateCount;
	}

	/**
	 * Sets how many times {@code @PreUpdate} ran.
	 *
	 * @param preUpdateCount New count.
	 */
	public void setPreUpdateCount(final Integer preUpdateCount) {
		this.preUpdateCount = preUpdateCount;
	}

	/**
	 * Counts the updates.
	 */
	@PreUpdate
	public void countUpdate() {
		this.preUpdateCount = (this.preUpdateCount == null ? 1 : this.preUpdateCount + 1);
	}

}
