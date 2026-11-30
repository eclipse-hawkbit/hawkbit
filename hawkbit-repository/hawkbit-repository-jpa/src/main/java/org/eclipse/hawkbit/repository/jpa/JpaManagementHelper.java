/**
 * Copyright (c) 2022 Bosch.IO GmbH and others
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.repository.jpa;

import java.util.Collections;
import java.util.List;
import java.util.function.LongFunction;

import jakarta.persistence.EntityManager;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.eclipse.hawkbit.repository.Identifiable;
import org.eclipse.hawkbit.repository.jpa.model.AbstractJpaBaseEntity;
import org.eclipse.hawkbit.repository.jpa.repository.NoCountSliceRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.repository.CrudRepository;
import org.springframework.util.CollectionUtils;
import org.springframework.util.ObjectUtils;

/**
 * A collection of static helper methods for the management classes
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class JpaManagementHelper {

    /**
     * Checks if an entity (e.g. passed by a caller, loaded in another, already finished, transaction) has to be re-read
     * before navigating its lazy relations. Hibernate can't load lazy relations of entities not managed by the current
     * persistence context (no lazy loading out of session). EclipseLink loads them, so with it no re-read is needed.
     *
     * @param entityManager the current entity manager
     * @param entity the entity to check
     * @return <code>true</code> if the entity shall be re-read in the current persistence context
     */
    public static boolean isDetached(final EntityManager entityManager, final Object entity) {
        return Jpa.JPA_VENDOR == Jpa.JpaVendor.HIBERNATE && !entityManager.contains(entity);
    }

    /**
     * Returns a JPA entity, which lazy relations could be navigated in the current transaction, for the passed entity.
     * Non JPA instances (not of the <code>jpaClass</code>) and detached entities (see {@link #isDetached}) are re-read
     * by id. The type is checked first, so {@link EntityManager#contains} is never called with a non-entity (Hibernate
     * throws <code>IllegalArgumentException</code> then).
     *
     * @param entityManager the current entity manager
     * @param jpaClass the JPA entity class
     * @param entity the passed entity
     * @param reload re-reads the entity by id in the current persistence context (shall not return a cached detached
     *         instance)
     * @return the passed entity if usable as is, the re-read one otherwise
     */
    public static <T> T managed(
            final EntityManager entityManager, final Class<T> jpaClass, final Identifiable<Long> entity, final LongFunction<T> reload) {
        if (jpaClass.isInstance(entity) && !isDetached(entityManager, entity)) {
            return jpaClass.cast(entity);
        }
        return reload.apply(entity.getId());
    }

    public static <T, J extends T> Page<T> findAllWithCountBySpec(
            final JpaSpecificationExecutor<J> repository, final List<Specification<J>> specList, final Pageable pageable) {
        if (CollectionUtils.isEmpty(specList)) {
            return convertPage(repository.findAll(Specification.unrestricted(), pageable), pageable);
        }

        return convertPage(repository.findAll(combineWithAnd(specList), pageable), pageable);
    }

    public static <T, J extends T> Page<T> convertPage(final Page<J> jpaAll, final Pageable pageable) {
        return new PageImpl<>(Collections.unmodifiableList(jpaAll.getContent()), pageable, jpaAll.getTotalElements());
    }

    public static <J> Specification<J> combineWithAnd(final List<Specification<J>> specList) {
        if (ObjectUtils.isEmpty(specList)) {
            return Specification.unrestricted();
        } else if (specList.size() == 1) {
            return specList.get(0);
        } else {
            Specification<J> specs = specList.get(0);
            for (final Specification<J> specification : specList.subList(1, specList.size())) {
                specs = specs.and(specification);
            }
            return specs;
        }
    }

    public static <T, J extends T> Slice<T> findAllWithoutCountBySpec(
            final NoCountSliceRepository<J> repository, final List<Specification<J>> specList, final Pageable pageable) {
        if (CollectionUtils.isEmpty(specList)) {
            return convertSlice(repository.findAllWithoutCount(pageable), pageable);
        }

        return convertSlice(repository.findAllWithoutCount(combineWithAnd(specList), pageable), pageable);
    }

    public static <T, J extends T> Slice<T> convertSlice(final Slice<J> jpaAll, final Pageable pageable) {
        return new PageImpl<>(Collections.unmodifiableList(jpaAll.getContent()), pageable, 0);
    }

    public static <J> long countBySpec(final JpaSpecificationExecutor<J> repository, final List<Specification<J>> specList) {
        if (CollectionUtils.isEmpty(specList)) {
            return repository.count(Specification.unrestricted());
        }

        return repository.count(combineWithAnd(specList));
    }

    public static <J extends AbstractJpaBaseEntity> J touch(
            final EntityManager entityManager, final CrudRepository<J, ?> repository, final J entity) {
        // merge base entity so optLockRevision gets updated and audit
        // log written because modifying e.g. metadata is modifying the base
        // entity itself for auditing purposes.
        final J result = entityManager.merge(entity);
        result.setLastModifiedAt(1);

        return repository.save(result);
    }
}
