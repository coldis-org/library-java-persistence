package org.coldis.library.test.persistence.repository;

import java.io.Serializable;
import java.util.Objects;

import jakarta.persistence.Embeddable;

/**
 * Embedded key with field access and no getters: id part values must be read from the fields.
 */
@Embeddable
public class TestFieldInsertKey implements Serializable {

	/** Serial. */
	private static final long serialVersionUID = 1L;

	/** Kind. */
	private Integer kind;

	/** Recipient. */
	private String recipient;

	/**
	 * Default constructor.
	 */
	public TestFieldInsertKey() {
		super();
	}

	/**
	 * Complete constructor.
	 *
	 * @param kind      Kind.
	 * @param recipient Recipient.
	 */
	public TestFieldInsertKey(final Integer kind, final String recipient) {
		super();
		this.kind = kind;
		this.recipient = recipient;
	}

	/**
	 * @see java.lang.Object#hashCode()
	 */
	@Override
	public int hashCode() {
		return Objects.hash(this.kind, this.recipient);
	}

	/**
	 * @see java.lang.Object#equals(java.lang.Object)
	 */
	@Override
	public boolean equals(final Object other) {
		return (this == other)
				|| ((other instanceof final TestFieldInsertKey key) && Objects.equals(this.kind, key.kind) && Objects.equals(this.recipient, key.recipient));
	}

}
