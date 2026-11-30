package org.coldis.library.test.persistence.repository;

import java.io.Serializable;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;

/**
 * Entity with an {@code @IdClass} key whose fields and properties are named differently, inserted
 * through {@code insertIfMissing}.
 */
@Entity
@IdClass(TestRenamedInsertKey.class)
public class TestRenamedInsertEntity implements Serializable {

	/** Serial. */
	private static final long serialVersionUID = 6086815325734573420L;

	/** Kind (id part). */
	private Integer kind;

	/** Recipient (id part). */
	private String recipient;

	/** Count. */
	private Long count;

	/**
	 * Default constructor.
	 */
	public TestRenamedInsertEntity() {
		super();
	}

	/**
	 * Complete constructor.
	 *
	 * @param kind      Kind.
	 * @param recipient Recipient.
	 * @param count     Count.
	 */
	public TestRenamedInsertEntity(final Integer kind, final String recipient, final Long count) {
		super();
		this.kind = kind;
		this.recipient = recipient;
		this.count = count;
	}

	/**
	 * Gets the kind.
	 *
	 * @return The kind.
	 */
	@Id
	public Integer getKind() {
		return this.kind;
	}

	/**
	 * Sets the kind.
	 *
	 * @param kind New kind.
	 */
	public void setKind(final Integer kind) {
		this.kind = kind;
	}

	/**
	 * Gets the recipient.
	 *
	 * @return The recipient.
	 */
	@Id
	public String getRecipient() {
		return this.recipient;
	}

	/**
	 * Sets the recipient.
	 *
	 * @param recipient New recipient.
	 */
	public void setRecipient(final String recipient) {
		this.recipient = recipient;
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
