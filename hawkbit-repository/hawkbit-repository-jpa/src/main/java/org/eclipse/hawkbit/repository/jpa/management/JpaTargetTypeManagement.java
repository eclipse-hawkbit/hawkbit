/**
 * Copyright (c) 2021 Bosch.IO GmbH and others
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.repository.jpa.management;

import java.util.Collection;
import java.util.Optional;
import java.util.function.ToLongFunction;

import jakarta.persistence.EntityManager;

import org.eclipse.hawkbit.repository.QuotaManagement;
import org.eclipse.hawkbit.repository.TargetTypeManagement;
import org.eclipse.hawkbit.repository.event.TenantAwareEvent;
import org.eclipse.hawkbit.repository.event.remote.TargetTypeDeletedEvent;
import org.eclipse.hawkbit.repository.event.remote.entity.TargetTypeUpdatedEvent;
import org.eclipse.hawkbit.repository.exception.AssignmentQuotaExceededException;
import org.eclipse.hawkbit.repository.exception.EntityNotFoundException;
import org.eclipse.hawkbit.repository.exception.TargetTypeInUseException;
import org.eclipse.hawkbit.repository.jpa.configuration.Constants;
import org.eclipse.hawkbit.repository.jpa.model.JpaDistributionSetType;
import org.eclipse.hawkbit.repository.jpa.model.JpaTargetType;
import org.eclipse.hawkbit.repository.jpa.model.JpaTargetType_;
import org.eclipse.hawkbit.repository.jpa.repository.DistributionSetTypeRepository;
import org.eclipse.hawkbit.repository.jpa.repository.TargetRepository;
import org.eclipse.hawkbit.repository.jpa.repository.TargetTypeRepository;
import org.eclipse.hawkbit.repository.jpa.specifications.TargetTypeSpecification;
import org.eclipse.hawkbit.repository.jpa.utils.QuotaHelper;
import org.eclipse.hawkbit.repository.model.DistributionSetType;
import org.eclipse.hawkbit.repository.model.TargetType;
import org.eclipse.hawkbit.repository.qfields.TargetTypeFields;
import org.eclipse.hawkbit.tenancy.TenantAwareCacheManager;
import org.eclipse.hawkbit.tenancy.TenantAwareCacheManager.CacheEvictEvent;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.event.EventListener;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

/**
 * JPA implementation of {@link TargetTypeManagement}.
 */
@Transactional(readOnly = true)
@Validated
@Service
@ConditionalOnBooleanProperty(prefix = "hawkbit.jpa", name = { "enabled", "target-type-management" }, matchIfMissing = true)
public class JpaTargetTypeManagement
        extends AbstractJpaRepositoryManagement
        <JpaTargetType, TargetTypeManagement.Create, TargetTypeManagement.Update, TargetTypeRepository, TargetTypeFields>
        implements TargetTypeManagement<JpaTargetType> {

    private static final String CACHE_TARGET_TYPE_NAME = "targetType";

    private final TargetRepository targetRepository;
    private final DistributionSetTypeRepository distributionSetTypeRepository;
    private final QuotaManagement quotaManagement;

    protected JpaTargetTypeManagement(
            final TargetTypeRepository targetTypeRepository, final EntityManager entityManager,
            final TargetRepository targetRepository,
            final DistributionSetTypeRepository distributionSetTypeRepository, final QuotaManagement quotaManagement) {
        super(targetTypeRepository, entityManager);
        this.targetRepository = targetRepository;
        this.distributionSetTypeRepository = distributionSetTypeRepository;
        this.quotaManagement = quotaManagement;
    }

    @Override
    protected void delete0(final Collection<Long> ids) {
        for (final Long id : ids) {
            if (targetRepository.countByTargetTypeId(id) > 0) {
                throw new TargetTypeInUseException("Cannot delete target type that is in use: " + id);
            }
        }

        super.delete0(ids);
    }

    @Override
    @Cacheable(value = CACHE_TARGET_TYPE_NAME, key = "#key")
    public Optional<TargetType> findByKey(final String key) {
        return jpaRepository.findOne(TargetTypeSpecification.hasKey(key)).map(TargetType.class::cast);
    }

    @Override
    public JpaTargetType getWithDistributionSetTypes(final long id) {
        // the dedicated fetch plan loads the distribution set types in the same query (bypassing the by-id cache which types are
        // without them), so the result could be used detached (Hibernate doesn't load lazy relations out of session)
        return jpaRepository.findOne(jpaRepository.byIdSpec(id), JpaTargetType_.GRAPH_TARGET_TYPE_DISTRIBUTION_SET_TYPES)
                .orElseThrow(() -> new EntityNotFoundException(TargetType.class, id));
    }

    // The update / delete remote events are delivered on all nodes, but they evict (as CacheEvictEvent) the by-id cache only.
    // So the by-key cache is evicted here - cluster wide. All the tenant's keys are evicted since the delete event has no key.
    @EventListener({ TargetTypeUpdatedEvent.class, TargetTypeDeletedEvent.class })
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void evictByKeyCache(final TenantAwareEvent event) {
        TenantAwareCacheManager.getInstance().onCacheEvictEvent(new CacheEvictEvent.Default(event.getTenant(), CACHE_TARGET_TYPE_NAME, null));
    }

    @Override
    @Transactional
    @Retryable(includes = ConcurrencyFailureException.class, maxRetriesString = Constants.RETRY_MAX, delayString = Constants.RETRY_DELAY)
    public TargetType assignCompatibleDistributionSetTypes(final long id, final Collection<Long> distributionSetTypeIds) {
        final Collection<JpaDistributionSetType> dsTypes = distributionSetTypeRepository.findAllById(distributionSetTypeIds);

        if (dsTypes.size() < distributionSetTypeIds.size()) {
            throw new EntityNotFoundException(
                    DistributionSetType.class, distributionSetTypeIds,
                    dsTypes.stream().map(DistributionSetType::getId).toList());
        }

        final JpaTargetType type = jpaRepository.getById(id);
        assertDistributionSetTypeQuota(id, distributionSetTypeIds.size(), typeId -> type.getDistributionSetTypes().size());
        dsTypes.forEach(type::addCompatibleDistributionSetType);

        return jpaRepository.save(type);
    }

    @Override
    @Transactional
    @Retryable(includes = ConcurrencyFailureException.class, maxRetriesString = Constants.RETRY_MAX, delayString = Constants.RETRY_DELAY)
    public TargetType unassignDistributionSetType(final long id, final long distributionSetTypeId) {
        final JpaTargetType type = jpaRepository.getById(id);
        if (!distributionSetTypeRepository.existsById(distributionSetTypeId)) {
            throw new EntityNotFoundException(DistributionSetType.class, distributionSetTypeId);
        }

        type.removeDistributionSetType(distributionSetTypeId);

        return jpaRepository.save(type);
    }

    /**
     * Enforces the quota specifying the maximum number of
     * {@link DistributionSetType}s per {@link TargetType}.
     *
     * @param id of the target type
     * @param requested number of distribution set types to check
     * @throws AssignmentQuotaExceededException if the software module type quota is exceeded
     */
    private void assertDistributionSetTypeQuota(final long id, final int requested, final ToLongFunction<Long> countFct) {
        QuotaHelper.assertAssignmentQuota(
                id, requested, quotaManagement.getMaxDistributionSetTypesPerTargetType(),
                DistributionSetType.class, TargetType.class, countFct);
    }
}
