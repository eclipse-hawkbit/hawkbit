/**
 * Copyright (c) 2015 Bosch Software Innovations GmbH and others
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.repository.jpa.management;

import static org.eclipse.hawkbit.context.AccessContext.asSystemAsTenant;
import static org.eclipse.hawkbit.context.AccessContext.asTenant;

import java.util.Set;

import jakarta.persistence.EntityManager;

import lombok.extern.slf4j.Slf4j;
import org.eclipse.hawkbit.artifact.ArtifactStorage;
import org.eclipse.hawkbit.context.AccessContext;
import org.eclipse.hawkbit.repository.SystemManagement;
import org.eclipse.hawkbit.repository.event.EventPublisherHolder;
import org.eclipse.hawkbit.repository.jpa.CurrentTenantCacheKeyGenerator;
import org.eclipse.hawkbit.repository.jpa.SystemManagementCacheKeyGenerator;
import org.eclipse.hawkbit.repository.jpa.configuration.Constants;
import org.eclipse.hawkbit.repository.jpa.model.JpaDistributionSetType;
import org.eclipse.hawkbit.repository.jpa.model.JpaSoftwareModuleType;
import org.eclipse.hawkbit.repository.jpa.model.JpaTenantMetaData;
import org.eclipse.hawkbit.repository.jpa.repository.ActionStatusCodeRepository;
import org.eclipse.hawkbit.repository.jpa.repository.DistributionSetRepository;
import org.eclipse.hawkbit.repository.jpa.repository.DistributionSetTagRepository;
import org.eclipse.hawkbit.repository.jpa.repository.DistributionSetTypeRepository;
import org.eclipse.hawkbit.repository.jpa.repository.RolloutRepository;
import org.eclipse.hawkbit.repository.jpa.repository.SoftwareModuleRepository;
import org.eclipse.hawkbit.repository.jpa.repository.SoftwareModuleTypeRepository;
import org.eclipse.hawkbit.repository.jpa.repository.TargetFilterQueryRepository;
import org.eclipse.hawkbit.repository.jpa.repository.TargetRepository;
import org.eclipse.hawkbit.repository.jpa.repository.TargetTagRepository;
import org.eclipse.hawkbit.repository.jpa.repository.TargetTypeRepository;
import org.eclipse.hawkbit.repository.jpa.repository.TenantConfigurationRepository;
import org.eclipse.hawkbit.repository.jpa.repository.TenantMetaDataRepository;
import org.eclipse.hawkbit.repository.jpa.utils.DeploymentHelper;
import org.eclipse.hawkbit.repository.model.DistributionSetType;
import org.eclipse.hawkbit.repository.model.SoftwareModuleType;
import org.eclipse.hawkbit.repository.model.TenantMetaData;
import org.eclipse.hawkbit.tenancy.TenantAwareCacheManager;
import org.eclipse.hawkbit.tenancy.TenantAwareCacheManager.CacheEvictEvent;
import org.eclipse.hawkbit.tenancy.Tenants;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.jpa.autoconfigure.JpaProperties;
import org.springframework.cache.Cache;
import org.springframework.cache.interceptor.KeyGenerator;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

/**
 * JPA implementation of {@link SystemManagement}.
 */
@Slf4j
@Transactional(readOnly = true)
@Validated
@Service
@ConditionalOnBooleanProperty(prefix = "hawkbit.jpa", name = { "enabled", "system-management" }, matchIfMissing = true)
public class JpaSystemManagement implements CurrentTenantCacheKeyGenerator, SystemManagement {

    private static final String CACHE_TENANT_INITIALIZED = "TenantInitialized";

    private final ActionStatusCodeRepository actionStatusCodeRepository;
    private final TargetRepository targetRepository;
    private final TargetTypeRepository targetTypeRepository;
    private final TargetTagRepository targetTagRepository;
    private final TargetFilterQueryRepository targetFilterQueryRepository;
    private final SoftwareModuleRepository softwareModuleRepository;
    private final SoftwareModuleTypeRepository softwareModuleTypeRepository;
    private final DistributionSetRepository distributionSetRepository;
    private final DistributionSetTypeRepository distributionSetTypeRepository;
    private final DistributionSetTagRepository distributionSetTagRepository;
    private final RolloutRepository rolloutRepository;
    private final TenantConfigurationRepository tenantConfigurationRepository;
    private final TenantMetaDataRepository tenantMetaDataRepository;
    private final SystemManagementCacheKeyGenerator currentTenantCacheKeyGenerator;
    private final PlatformTransactionManager txManager;
    private final EntityManager entityManager;

    @Nullable
    private ArtifactStorage artifactStorage;

    @SuppressWarnings("squid:S00107")
    protected JpaSystemManagement(
            final ActionStatusCodeRepository actionStatusCodeRepository,
            final TargetRepository targetRepository, final TargetTypeRepository targetTypeRepository,
            final TargetTagRepository targetTagRepository, final TargetFilterQueryRepository targetFilterQueryRepository,
            final SoftwareModuleRepository softwareModuleRepository, final SoftwareModuleTypeRepository softwareModuleTypeRepository,
            final DistributionSetRepository distributionSetRepository, final DistributionSetTypeRepository distributionSetTypeRepository,
            final DistributionSetTagRepository distributionSetTagRepository, final RolloutRepository rolloutRepository,
            final TenantConfigurationRepository tenantConfigurationRepository, final TenantMetaDataRepository tenantMetaDataRepository,
            final SystemManagementCacheKeyGenerator currentTenantCacheKeyGenerator,
            final PlatformTransactionManager txManager,
            final EntityManager entityManager,
            final JpaProperties properties) {
        this.actionStatusCodeRepository = actionStatusCodeRepository;
        this.targetRepository = targetRepository;
        this.targetTypeRepository = targetTypeRepository;
        this.targetTagRepository = targetTagRepository;
        this.targetFilterQueryRepository = targetFilterQueryRepository;
        this.softwareModuleRepository = softwareModuleRepository;
        this.softwareModuleTypeRepository = softwareModuleTypeRepository;
        this.distributionSetRepository = distributionSetRepository;
        this.distributionSetTypeRepository = distributionSetTypeRepository;
        this.distributionSetTagRepository = distributionSetTagRepository;
        this.rolloutRepository = rolloutRepository;
        this.tenantConfigurationRepository = tenantConfigurationRepository;
        this.tenantMetaDataRepository = tenantMetaDataRepository;
        this.currentTenantCacheKeyGenerator = currentTenantCacheKeyGenerator;
        this.txManager = txManager;
        this.entityManager = entityManager;
    }

    @Autowired(required = false) // it's not required on dmf/ddi only instances
    public void setArtifactStorage(final ArtifactStorage artifactStorage) {
        this.artifactStorage = artifactStorage;
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS)
    public KeyGenerator currentTenantKeyGenerator() {
        return currentTenantCacheKeyGenerator.currentTenantKeyGenerator();
    }

    @Override
    public TenantMetaData getTenantMetadata() {
        return getTenantMetadata0(true);
    }

    @Override
    public TenantMetaData getTenantMetadataWithoutDetails() {
        return getTenantMetadata0(false);
    }

    /**
     * Initializes the current tenant, if there is one and it is not yet initialized - creates its tenant metadata and the standard
     * software module and distribution set types. The result is cached per tenant.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void ensureTenantInitialized() {
        final String tenant = AccessContext.tenant();
        if (tenant == null) {
            return;
        }
        final Cache cache = TenantAwareCacheManager.getInstance().getCache(CACHE_TENANT_INITIALIZED);
        if (cache.get(tenant) == null) {
            getTenantMetadata0(false);
            cache.put(tenant, Boolean.TRUE);
        }
    }

    @Override
    @Transactional
    @Retryable(includes = ConcurrencyFailureException.class, maxRetriesString = Constants.RETRY_MAX, delayString = Constants.RETRY_DELAY)
    public TenantMetaData updateTenantMetadata(final long defaultDsType) {
        final JpaTenantMetaData data = (JpaTenantMetaData) getTenantMetadataWithoutDetails();
        data.setDefaultDsType(distributionSetTypeRepository.getById(defaultDsType));
        return tenantMetaDataRepository.save(data);
    }

    @Override
    @Retryable(includes = ConcurrencyFailureException.class, maxRetriesString = Constants.RETRY_MAX, delayString = Constants.RETRY_DELAY)
    public void deleteTenant(final String t) {
        if (artifactStorage == null) {
            throw new IllegalStateException("Artifact repository is not available. Can't delete tenant.");
        }

        final String tenant = Tenants.normalize(t);
        asTenant(tenant, () -> DeploymentHelper.runInNewTransaction("deleteTenant", status -> {
            tenantMetaDataRepository.deleteByTenant(tenant);
            tenantConfigurationRepository.deleteByTenant(tenant);
            actionStatusCodeRepository.deleteByTenant(tenant);
            targetRepository.deleteByTenant(tenant);
            targetFilterQueryRepository.deleteByTenant(tenant);
            rolloutRepository.deleteByTenant(tenant);
            targetTypeRepository.deleteByTenant(tenant);
            targetTagRepository.deleteByTenant(tenant);
            distributionSetTagRepository.deleteByTenant(tenant);
            distributionSetRepository.deleteByTenant(tenant);
            distributionSetTypeRepository.deleteByTenant(tenant);
            softwareModuleRepository.deleteByTenant(tenant);
            artifactStorage.deleteByTenant(tenant);
            softwareModuleTypeRepository.deleteByTenant(tenant);
            return null;
        }, txManager));
        // evicted synchronously on this node (the event listeners are called asynchronously), the event evicts on the other nodes
        TenantAwareCacheManager.getInstance().onCacheEvictEvent(new CacheEvictEvent.Default(tenant, null, null));
        EventPublisherHolder.getInstance().getEventPublisher().publishEvent(new CacheEvictEvent.Default(tenant, null, null));
    }

    private static String currentTenant() {
        final String tenant = AccessContext.tenant();
        if (tenant == null) {
            throw new IllegalStateException("AccessContext not set");
        }
        return tenant;
    }

    // returns the tenant metadata of the current tenant, initializes the tenant if it doesn't exist
    private TenantMetaData getTenantMetadata0(final boolean withDetails) {
        final String tenant = currentTenant();
        final TenantMetaData metaData = withDetails
                ? tenantMetaDataRepository.findWitDetailsByTenant(tenant)
                : tenantMetaDataRepository.findByTenant(tenant);
        if (metaData != null) {
            return metaData;
        }

        log.info("Initializing tenant {}", tenant);
        try {
            return createTenantMetadata0(tenant);
        } catch (final RuntimeException e) {
            // a concurrent call could have initialized it meanwhile - read in a new transaction, so the read isn't from the snapshot
            // of a caller's transaction (e.g. with repeatable read isolation)
            final TenantMetaData concurrentlyCreated = DeploymentHelper.runInNewTransaction(
                    "initial-tenant-creation-reread", _ -> tenantMetaDataRepository.findWitDetailsByTenant(tenant), txManager);
            if (concurrentlyCreated == null) {
                throw e;
            }
            return concurrentlyCreated;
        }
    }

    private DistributionSetType createStandardSoftwareDataSetup() {
        final SoftwareModuleType app = softwareModuleTypeRepository.save(
                new JpaSoftwareModuleType(
                        org.eclipse.hawkbit.repository.Constants.SMT_DEFAULT_APP_KEY,
                        org.eclipse.hawkbit.repository.Constants.SMT_DEFAULT_APP_NAME,
                        "Application Addons", Integer.MAX_VALUE));
        final SoftwareModuleType os = softwareModuleTypeRepository.save(
                new JpaSoftwareModuleType(
                        org.eclipse.hawkbit.repository.Constants.SMT_DEFAULT_OS_KEY,
                        org.eclipse.hawkbit.repository.Constants.SMT_DEFAULT_OS_NAME,
                        "Core firmware or operating system", 1));

        // make sure the module types get their IDs
        entityManager.flush();

        distributionSetTypeRepository
                .save(new JpaDistributionSetType(org.eclipse.hawkbit.repository.Constants.DST_DEFAULT_OS_ONLY_KEY,
                        org.eclipse.hawkbit.repository.Constants.DST_DEFAULT_OS_ONLY_NAME,
                        "Default type with Firmware/OS only.").setMandatoryModuleTypes(Set.of(os)));

        distributionSetTypeRepository
                .save(new JpaDistributionSetType(org.eclipse.hawkbit.repository.Constants.DST_DEFAULT_APP_ONLY_KEY,
                        org.eclipse.hawkbit.repository.Constants.DST_DEFAULT_APP_ONLY_NAME,
                        "Default type with app(s) only.").setMandatoryModuleTypes(Set.of(app)));

        return distributionSetTypeRepository
                .save(new JpaDistributionSetType(org.eclipse.hawkbit.repository.Constants.DST_DEFAULT_OS_WITH_APPS_KEY,
                        org.eclipse.hawkbit.repository.Constants.DST_DEFAULT_OS_WITH_APPS_NAME,
                        "Default type with Firmware/OS and optional app(s).")
                        .setMandatoryModuleTypes(Set.of(os))
                        .setOptionalModuleTypes(Set.of(app)));
    }

    private TenantMetaData createTenantMetadata0(final String tenant) {
        try {
            currentTenantCacheKeyGenerator.setTenantInCreation(tenant);
            return createInitialTenantMetaData(tenant);
        } finally {
            currentTenantCacheKeyGenerator.removeTenantInCreation();
        }
    }

    // creates in a new transaction, run as the tenant - so the tenant discriminator is set for the created types
    private TenantMetaData createInitialTenantMetaData(final String tenant) {
        return asSystemAsTenant(tenant, () -> DeploymentHelper.runInNewTransaction("initial-tenant-creation", status -> {
            final DistributionSetType defaultDsType = createStandardSoftwareDataSetup();
            return tenantMetaDataRepository.save(new JpaTenantMetaData(tenant, defaultDsType));
        }, txManager));
    }
}
