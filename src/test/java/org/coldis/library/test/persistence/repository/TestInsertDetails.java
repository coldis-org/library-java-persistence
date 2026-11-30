package org.coldis.library.test.persistence.repository;

import java.io.Serializable;

import jakarta.persistence.Embeddable;

/**
 * Embedded part of {@link TestInsertEntity} (exercises the expansion of embedded attributes).
 */
@Embeddable
public class TestInsertDetails implements Serializable {

	/** Serial. */
	private static final long serialVersionUID = 4120597318820446197L;

	/** Label. */
	private String label;

	/** Weight. */
	private Integer weight;

	/**
	 * Default constructor.
	 */
	public TestInsertDetails() {
		super();
	}

	/**
	 * Complete constructor.
	 *
	 * @param label  Label.
	 * @param weight Weight.
	 */
	public TestInsertDetails(final String label, final Integer weight) {
		super();
		this.label = label;
		this.weight = weight;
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
	 * Gets the weight.
	 *
	 * @return The weight.
	 */
	public Integer getWeight() {
		return this.weight;
	}

	/**
	 * Sets the weight.
	 *
	 * @param weight New weight.
	 */
	public void setWeight(final Integer weight) {
		this.weight = weight;
	}

}
