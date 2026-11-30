package org.coldis.library.test.persistence.repository;

import java.io.Serializable;
import java.util.Objects;

import jakarta.persistence.Embeddable;

/**
 * Composite key of {@link TestCompositeInsertEntity} ({@code @IdClass}) and of
 * {@link TestEmbeddedIdInsertEntity} ({@code @EmbeddedId}).
 */
@Embeddable
public class TestCompositeInsertKey implements Serializable {

	/** Serial. */
	private static final long serialVersionUID = 1938409862247331180L;

	/** Kind. */
	private Integer kind;

	/** Recipient. */
	private String recipient;

	/**
	 * Default constructor.
	 */
	public TestCompositeInsertKey() {
		super();
	}

	/**
	 * Complete constructor.
	 *
	 * @param kind      Kind.
	 * @param recipient Recipient.
	 */
	public TestCompositeInsertKey(final Integer kind, final String recipient) {
		super();
		this.kind = kind;
		this.recipient = recipient;
	}

	/**
	 * Gets the kind.
	 *
	 * @return The kind.
	 */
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
		return (this == other) || ((other instanceof final TestCompositeInsertKey key) && Objects.equals(this.kind, key.kind)
				&& Objects.equals(this.recipient, key.recipient));
	}

}
