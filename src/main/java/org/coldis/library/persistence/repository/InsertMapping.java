package org.coldis.library.persistence.repository;

import java.beans.PropertyDescriptor;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.metamodel.mapping.BasicValuedModelPart;
import org.hibernate.metamodel.mapping.ModelPart;
import org.hibernate.metamodel.mapping.ModelPartContainer;
import org.hibernate.persister.entity.AbstractEntityPersister;
import org.hibernate.persister.entity.EntityPersister;
import org.hibernate.query.BindableType;
import org.springframework.beans.BeanUtils;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.util.ReflectionUtils;

import jakarta.persistence.EntityManager;
import jakarta.persistence.IdClass;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.ManagedType;
import jakarta.persistence.metamodel.SingularAttribute;

/**
 * How {@link PostgresJpaRepository#insertIfMissing(Object, Map)} writes an entity's id and given
 * values. This is the one place that reads Hibernate's internal mapping model (persister and
 * attribute mappings, for each attribute's bind type), so a Hibernate upgrade touches this class
 * only; the repository builds and runs the statement.
 *
 * <p>Written against Hibernate 6.6.x. It relies on Hibernate's internal mapping model ({@code EntityPersister}, {@code ModelPart},
 * {@code JdbcMapping}), which isn't a stable API: re-check it on each Hibernate upgrade. The tests of
 * single, {@code @EmbeddedId} and {@code @IdClass} ids, and of a converted value stored as JSONB,
 * guard it.
 *
 * <p>Every path comes from the JPA metamodel: the id paths from the entity's id attribute(s), and
 * each value path from an attribute name the caller gives, checked against the metamodel. Values
 * are bound with the attribute's own Hibernate type, so its {@code AttributeConverter} applies.
 */
final class InsertMapping {

	/**
	 * A written attribute: its path in the insert and its Hibernate type.
	 *
	 * @param path Attribute path (embedded parts as {@code embedded.part}).
	 * @param type Hibernate type of the attribute, converter included, used to bind its value.
	 */
	record InsertedAttribute(
			String path,
			BindableType<Object> type) {}

	/**
	 * A part of the id.
	 *
	 * @param attribute The written attribute.
	 * @param accessor  The id object's getter or field holding the part's value (decided once: the
	 *                      getter when there is one, otherwise the field), or {@code null} when the id
	 *                      object is the value (a single basic id).
	 */
	record IdPart(
			InsertedAttribute attribute,
			Member accessor) {

		/**
		 * Reads the part's value from an id.
		 *
		 * @param  id Id.
		 * @return    The part's value.
		 */
		Object readValue(
				final Object id) {
			final Object value;
			if (this.accessor == null) {
				value = id;
			}
			else if (this.accessor instanceof final Method getter) {
				value = ReflectionUtils.invokeMethod(getter, id);
			}
			else {
				value = ReflectionUtils.getField((Field) this.accessor, id);
			}
			return value;
		}

	}

	/**
	 * Creates an id part, deciding once how its value is read from the id object: through the getter
	 * of that property when there is one (property access), otherwise through the field of that name
	 * (field access). JPA requires id classes and embedded ids to name them after the attribute.
	 *
	 * @param  attribute    The written attribute.
	 * @param  idType       Id object type ({@code null} for a single basic id).
	 * @param  propertyName Property (attribute) name in the id object ({@code null} for a single basic
	 *                          id).
	 * @return              The id part.
	 */
	static IdPart createIdPart(
			final InsertedAttribute attribute,
			final Class<?> idType,
			final String propertyName) {
		Member accessor = null;
		if (propertyName != null) {
			final PropertyDescriptor property = BeanUtils.getPropertyDescriptor(idType, propertyName);
			if ((property != null) && (property.getReadMethod() != null)) {
				accessor = property.getReadMethod();
			}
			else {
				accessor = ReflectionUtils.findField(idType, propertyName);
			}
			if (accessor == null) {
				throw new IllegalArgumentException("insertIfMissing found no getter or field for id part " + propertyName + " in " + idType.getName());
			}
			if (accessor instanceof final Method getter) {
				ReflectionUtils.makeAccessible(getter);
			}
			else {
				ReflectionUtils.makeAccessible((Field) accessor);
			}
		}
		return new IdPart(attribute, accessor);
	}

	/** Entity name (for messages). */
	private final String entityName;

	/** JPA metamodel type of the entity. */
	private final EntityType<?> entityType;

	/** Hibernate persister of the entity. */
	private final EntityPersister persister;

	/** Id parts. */
	private final List<IdPart> idParts;

	/** Value attributes already resolved, by path. */
	private final Map<String, InsertedAttribute> valueAttributes = new ConcurrentHashMap<>();

	/**
	 * Creates the mapping of an entity.
	 *
	 * @param entityManager Entity manager.
	 * @param domainClass   Entity class.
	 * @param entityName    Entity name.
	 */
	InsertMapping(final EntityManager entityManager, final Class<?> domainClass, final String entityName) {
		this.entityName = entityName;
		this.entityType = entityManager.getMetamodel().entity(domainClass);
		this.persister = entityManager.getEntityManagerFactory().unwrap(SessionFactoryImplementor.class).getMappingMetamodel().getEntityDescriptor(domainClass);
		if (this.persister.getEntityMetamodel().isInherited() || this.persister.getEntityMetamodel().hasSubclasses()) {
			throw new IllegalArgumentException("insertIfMissing does not support entities in an inheritance hierarchy: " + entityName);
		}
		if ((this.persister instanceof final AbstractEntityPersister tablePersister) && (tablePersister.getTableSpan() > 1)) {
			throw new IllegalArgumentException("insertIfMissing does not support entities spanning more than one table (secondary tables): " + entityName);
		}
		this.idParts = List.copyOf(this.collectIdParts());
	}

	/**
	 * Creates a written attribute from its Hibernate mapping.
	 *
	 * @param  path Attribute path.
	 * @param  part Hibernate mapping of the attribute.
	 * @return      The written attribute.
	 */
	@SuppressWarnings("unchecked")
	private InsertedAttribute createInsertedAttribute(
			final String path,
			final ModelPart part) {
		if (!((part instanceof final BasicValuedModelPart basicPart) && (basicPart.getJdbcMapping() instanceof BindableType))) {
			throw new IllegalArgumentException("insertIfMissing can only write basic attributes: " + this.entityName + "." + path);
		}
		return new InsertedAttribute(path, (BindableType<Object>) ((BasicValuedModelPart) part).getJdbcMapping());
	}

	/**
	 * Sorts attributes by name. The id parts are taken in this order, which doesn't depend on the JVM
	 * or the metamodel's iteration order: the lock order of concurrent batches, across instances,
	 * depends on it.
	 *
	 * @param  <A>        Attribute type.
	 * @param  attributes Attributes.
	 * @param  nameOf     Reads an attribute's name.
	 * @return            The attributes, sorted by name.
	 */
	static <A> List<A> sortByName(
			final Collection<A> attributes,
			final Function<A, String> nameOf) {
		return attributes.stream().sorted(Comparator.comparing(nameOf)).toList();
	}

	/**
	 * Collects the id parts from the metamodel: a single basic id, the parts of an
	 * {@code @EmbeddedId}, or the attributes of an {@code @IdClass}.
	 *
	 * @return The id parts.
	 */
	private List<IdPart> collectIdParts() {
		final List<IdPart> parts = new ArrayList<>();
		if (this.entityType.hasSingleIdAttribute()) {
			final SingularAttribute<?, ?> idAttribute = this.entityType.getId(this.entityType.getIdType().getJavaType());
			final ModelPart idPart = this.persister.findSubPart(idAttribute.getName(), null);
			if (idAttribute.getPersistentAttributeType() == Attribute.PersistentAttributeType.EMBEDDED) {
				for (final SingularAttribute<?, ?> partAttribute : InsertMapping.sortByName(((ManagedType<?>) idAttribute.getType()).getSingularAttributes(),
						Attribute::getName)) {
					final String path = idAttribute.getName() + "." + partAttribute.getName();
					parts.add(InsertMapping.createIdPart(this.createInsertedAttribute(path, ((ModelPartContainer) idPart).findSubPart(partAttribute.getName(), null)),
							idAttribute.getJavaType(), partAttribute.getName()));
				}
			}
			else {
				parts.add(InsertMapping.createIdPart(this.createInsertedAttribute(idAttribute.getName(), idPart), null, null));
			}
		}
		else {
			// The metamodel has no id type for an @IdClass entity: the id class is the annotation's.
			final Class<?> idClass = AnnotationUtils.findAnnotation(this.entityType.getJavaType(), IdClass.class).value();
			for (final SingularAttribute<?, ?> idClassAttribute : InsertMapping.sortByName(this.entityType.getIdClassAttributes(), Attribute::getName)) {
				parts.add(InsertMapping.createIdPart(
						this.createInsertedAttribute(idClassAttribute.getName(), this.persister.findSubPart(idClassAttribute.getName(), null)),
						idClass, idClassAttribute.getName()));
			}
		}
		return parts;
	}

	/**
	 * Gets the id parts.
	 *
	 * @return The id parts.
	 */
	List<IdPart> getIdParts() {
		return this.idParts;
	}

	/**
	 * Resolves a value attribute from its path, checking it against the metamodel: it must name an
	 * existing basic attribute (embedded parts as dotted paths) that is not part of the id, not a
	 * collection and not an association.
	 *
	 * @param  path Attribute path given by the caller.
	 * @return      The written attribute.
	 */
	private InsertedAttribute resolveValueAttribute(
			final String path) {
		ManagedType<?> managedType = this.entityType;
		ModelPartContainer mappedPart = this.persister;
		ModelPart part = null;
		boolean isIdPart = false;
		// The written path is rebuilt from the names the metamodel returns, never from the caller's key.
		final List<String> canonicalSegments = new ArrayList<>();
		final String[] segments = path.split("\\.", -1);
		for (int index = 0; index < segments.length; index++) {
			final String segment = segments[index];
			final boolean isFirst = (index == 0);
			final Attribute<?, ?> attribute = (managedType == null ? null
					: managedType.getAttributes().stream().filter(candidate -> candidate.getName().equals(segment)).findFirst().orElse(null));
			if (attribute == null) {
				throw new IllegalArgumentException("insertIfMissing got an unknown attribute: " + this.entityName + "." + path);
			}
			if (attribute.isCollection()) {
				throw new IllegalArgumentException("insertIfMissing can't write a collection attribute: " + this.entityName + "." + path);
			}
			if (attribute.isAssociation()) {
				throw new IllegalArgumentException("insertIfMissing can't write an association attribute: " + this.entityName + "." + path);
			}
			isIdPart = isIdPart || ((attribute instanceof final SingularAttribute<?, ?> singularAttribute) && singularAttribute.isId())
					|| (isFirst && this.idParts.stream().anyMatch(idPart -> idPart.attribute().path().equals(segment)));
			canonicalSegments.add(attribute.getName());
			part = mappedPart.findSubPart(attribute.getName(), null);
			final boolean isLast = (index == (segments.length - 1));
			if (attribute.getPersistentAttributeType() == Attribute.PersistentAttributeType.EMBEDDED) {
				if (isLast) {
					throw new IllegalArgumentException(
							"insertIfMissing writes embedded attributes part by part (as embedded.part): " + this.entityName + "." + path);
				}
				managedType = (ManagedType<?>) ((SingularAttribute<?, ?>) attribute).getType();
				mappedPart = (ModelPartContainer) part;
			}
			else {
				managedType = null;
			}
		}
		if (isIdPart) {
			throw new IllegalArgumentException("insertIfMissing takes the id as its own argument, not as a value: " + this.entityName + "." + path);
		}
		return this.createInsertedAttribute(String.join(".", canonicalSegments), part);
	}

	/**
	 * Gets a value attribute from its path, resolved and checked once.
	 *
	 * @param  path Attribute path given by the caller.
	 * @return      The written attribute.
	 */
	InsertedAttribute getValueAttribute(
			final String path) {
		return this.valueAttributes.computeIfAbsent(path, this::resolveValueAttribute);
	}

}
