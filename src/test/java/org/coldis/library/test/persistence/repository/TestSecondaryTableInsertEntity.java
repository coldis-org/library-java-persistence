package org.coldis.library.test.persistence.repository;

import java.io.Serializable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.SecondaryTable;

/**
 * Entity spanning a secondary table, which {@code insertIfMissing} rejects (one insert can't write
 * both tables).
 */
@Entity
@SecondaryTable(name = "test_secondary_table_insert_detail")
public class TestSecondaryTableInsertEntity implements Serializable {

	/** Serial. */
	private static final long serialVersionUID = 1L;

	/** Code (assigned id). */
	private String code;

	/** Detail (in the secondary table). */
	private String detail;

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
	 * Gets the detail.
	 *
	 * @return The detail.
	 */
	@Column(table = "test_secondary_table_insert_detail")
	public String getDetail() {
		return this.detail;
	}

	/**
	 * Sets the detail.
	 *
	 * @param detail New detail.
	 */
	public void setDetail(final String detail) {
		this.detail = detail;
	}

}
