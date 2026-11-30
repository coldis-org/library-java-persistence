package org.coldis.library.test.persistence.repository;

import java.io.Serializable;
import java.util.Objects;

/**
 * Composite key whose fields are named differently from its properties (getters), with no
 * {@code toString} and not comparable: id part values must be read through the getters and sorted
 * by their parts.
 */
public class TestRenamedInsertKey implements Serializable {

	/** Serial. */
	private static final long serialVersionUID = 1L;

	/** Kind (property {@code kind}). */
	private Integer kindCode;

	/** Recipient (property {@code recipient}). */
	private String recipientText;

	/**
	 * Default constructor.
	 */
	public TestRenamedInsertKey() {
		super();
	}

	/**
	 * Complete constructor.
	 *
	 * @param kind      Kind.
	 * @param recipient Recipient.
	 */
	public TestRenamedInsertKey(final Integer kind, final String recipient) {
		super();
		this.kindCode = kind;
		this.recipientText = recipient;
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
	 * Sets the kind.
	 *
	 * @param kind New kind.
	 */
	public void setKind(final Integer kind) {
		this.kindCode = kind;
	}

	/**
	 * Gets the recipient.
	 *
	 * @return The recipient.
	 */
	public String getRecipient() {
		return this.recipientText;
	}

	/**
	 * Sets the recipient.
	 *
	 * @param recipient New recipient.
	 */
	public void setRecipient(final String recipient) {
		this.recipientText = recipient;
	}

	/**
	 * @see java.lang.Object#hashCode()
	 */
	@Override
	public int hashCode() {
		return Objects.hash(this.kindCode, this.recipientText);
	}

	/**
	 * @see java.lang.Object#equals(java.lang.Object)
	 */
	@Override
	public boolean equals(final Object other) {
		return (this == other) || ((other instanceof final TestRenamedInsertKey key) && Objects.equals(this.kindCode, key.kindCode)
				&& Objects.equals(this.recipientText, key.recipientText));
	}

}
