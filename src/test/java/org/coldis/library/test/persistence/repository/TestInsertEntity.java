package org.coldis.library.test.persistence.repository;

import java.io.Serializable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.coldis.library.model.view.ModelView;
import org.coldis.library.persistence.converter.MapJsonConverter;
import org.coldis.library.persistence.converter.TypableJsonConverter;
import org.coldis.library.test.persistence.model.TestObject;

import com.fasterxml.jackson.annotation.JsonView;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

/**
 * Entity with an assigned id, converted JSON attributes, an embedded part, an association and a
 * collection, inserted through {@code insertIfMissing}.
 */
@Entity
public class TestInsertEntity implements Serializable {

	/** Serial. */
	private static final long serialVersionUID = -2218430457726312063L;

	/** Code (assigned id). */
	private String code;

	/** Counter. */
	private Long counter;

	/** Typable JSON attribute. */
	private TestObject attribute;

	/** Map JSON attribute (read as an empty map when null, as some entities do). */
	private Map<String, Object> options;

	/** Embedded details. */
	private TestInsertDetails details;

	/** Parent (an association, which insertIfMissing can't write). */
	private TestInsertEntity parent;

	/** Tags (a collection, which insertIfMissing can't write). */
	private List<String> tags;

	/**
	 * Default constructor.
	 */
	public TestInsertEntity() {
		super();
	}

	/**
	 * Complete constructor.
	 *
	 * @param code    Code.
	 * @param counter Counter.
	 */
	public TestInsertEntity(final String code, final Long counter) {
		super();
		this.code = code;
		this.counter = counter;
	}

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

	/**
	 * Gets the attribute.
	 *
	 * @return The attribute.
	 */
	@Column(columnDefinition = "JSON")
	@Convert(converter = TypableJsonConverter.class)
	@JsonView({ ModelView.Persistent.class, ModelView.Public.class })
	public TestObject getAttribute() {
		return this.attribute;
	}

	/**
	 * Sets the attribute.
	 *
	 * @param attribute New attribute.
	 */
	public void setAttribute(final TestObject attribute) {
		this.attribute = attribute;
	}

	/**
	 * Gets the options (an empty map when none).
	 *
	 * @return The options.
	 */
	@Column(columnDefinition = "JSONB")
	@Convert(converter = MapJsonConverter.class)
	public Map<String, Object> getOptions() {
		this.options = (this.options == null ? new HashMap<>() : this.options);
		return this.options;
	}

	/**
	 * Sets the options.
	 *
	 * @param options New options.
	 */
	public void setOptions(final Map<String, Object> options) {
		this.options = options;
	}

	/**
	 * Gets the details.
	 *
	 * @return The details.
	 */
	@Embedded
	public TestInsertDetails getDetails() {
		return this.details;
	}

	/**
	 * Sets the details.
	 *
	 * @param details New details.
	 */
	public void setDetails(final TestInsertDetails details) {
		this.details = details;
	}

	/**
	 * Gets the parent.
	 *
	 * @return The parent.
	 */
	@ManyToOne
	public TestInsertEntity getParent() {
		return this.parent;
	}

	/**
	 * Sets the parent.
	 *
	 * @param parent New parent.
	 */
	public void setParent(final TestInsertEntity parent) {
		this.parent = parent;
	}

	/**
	 * Gets the tags.
	 *
	 * @return The tags.
	 */
	@ElementCollection
	public List<String> getTags() {
		return this.tags;
	}

	/**
	 * Sets the tags.
	 *
	 * @param tags New tags.
	 */
	public void setTags(final List<String> tags) {
		this.tags = tags;
	}

}
