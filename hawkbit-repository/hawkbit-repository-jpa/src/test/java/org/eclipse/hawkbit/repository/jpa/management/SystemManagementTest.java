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

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.hawkbit.repository.test.util.SecurityContextSwitch.withTenantAndUser;
import static org.eclipse.hawkbit.repository.test.util.SecurityContextSwitch.withTenantAndUserAndAllPermissions;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.function.Supplier;

import javax.sql.DataSource;

import org.eclipse.hawkbit.auth.SpRole;
import org.eclipse.hawkbit.repository.Constants;
import org.eclipse.hawkbit.repository.jpa.AbstractJpaIntegrationTest;
import org.eclipse.hawkbit.repository.model.ArtifactUpload;
import org.eclipse.hawkbit.repository.model.DistributionSet;
import org.eclipse.hawkbit.repository.model.SoftwareModule;
import org.eclipse.hawkbit.repository.model.Target;
import org.eclipse.hawkbit.repository.model.TenantMetaData;
import org.eclipse.hawkbit.repository.test.util.DisposableSqlTestDatabaseExtension;
import org.eclipse.hawkbit.repository.test.util.SecurityContextSwitch;
import org.eclipse.hawkbit.repository.test.util.WithUser;
import org.eclipse.hawkbit.tenancy.Tenants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Feature: Component Tests - Repository<br/>
 * Story: System Management
 */
@ExtendWith(DisposableSqlTestDatabaseExtension.class)
class SystemManagementTest extends AbstractJpaIntegrationTest {

    @Autowired
    private DataSource dataSource;

    /**
     * Ensures that the tenants are all tenants and not only the one which currently is logged in
     */
    @Test
    void tenantsReturnsAllTenantsNotOnlyWhichLoggedIn() {
        assertThat(Tenants.tenants()).hasSize(1);
        createTestTenantsForSystemStatistics(2, 0, 0, 0);
        assertThat(Tenants.tenants()).hasSize(3);
    }

    /**
     * Verifies that the tenant metadata read initializes a fresh tenant once - with the standard software module and distribution
     * set types and the default distribution set type.
     */
    @Test
    void tenantMetadataInitializesTenant() {
        final String tenant = "FRESH";

        final TenantMetaData metaData = asFreshTenant(tenant, systemManagement::getTenantMetadata);

        assertThat(metaData.getTenant()).isEqualTo(tenant);
        assertThat(metaData.getDefaultDsType().getKey()).isEqualTo(Constants.DST_DEFAULT_OS_WITH_APPS_KEY);
        assertThat(count(tenant, softwareModuleTypeRepository::count)).isEqualTo(2);
        assertThat(count(tenant, distributionSetTypeRepository::count)).isEqualTo(3);
        // not initialized again
        assertThat(asFreshTenant(tenant, systemManagement::getTenantMetadata).getId()).isEqualTo(metaData.getId());
        assertThat(count(tenant, softwareModuleTypeRepository::count)).isEqualTo(2);
    }

    /**
     * Verifies that the software module type and distribution set type managements initialize a fresh tenant.
     */
    @Test
    void typeManagementsInitializeTenant() {
        assertThat(asFreshTenant("FRESH_SMT", () -> softwareModuleTypeManagement.findByKey(Constants.SMT_DEFAULT_OS_KEY))).isPresent();
        assertThat(tenantMetaDataRepository.findByTenant("FRESH_SMT")).isNotNull();

        assertThat(asFreshTenant("FRESH_DST", () -> distributionSetTypeManagement.findAll(Pageable.unpaged())).getTotalElements())
                .isEqualTo(3);
        assertThat(tenantMetaDataRepository.findByTenant("FRESH_DST")).isNotNull();
    }

    /**
     * Verifies that the other managements don't initialize a fresh tenant - no data is a valid result for them.
     */
    @Test
    void otherManagementsDoNotInitializeTenant() {
        final String tenant = "NOT_INITIALIZED";

        assertThat(asFreshTenant(tenant, () -> softwareModuleManagement.findAll(Pageable.unpaged()))).isEmpty();
        assertThat(asFreshTenant(tenant, () -> distributionSetManagement.findAll(Pageable.unpaged()))).isEmpty();

        assertThat(tenantMetaDataRepository.findByTenant(tenant)).isNull();
        assertThat(count(tenant, softwareModuleTypeRepository::count)).isZero();
    }

    /**
     * Verifies that a legacy tenant stored with surrounding spaces is resolved by the trimmed upper case runtime tenant and isn't
     * initialized again.
     */
    @Test
    void legacyTenantWithSpacesIsResolvedAndNotInitializedAgain() {
        final long id = asFreshTenant("LEGACY", systemManagement::getTenantMetadata).getId();
        // simulates a legacy tenant - JpaTenantMetaData always normalizes the tenant, so the raw value is set with native SQL
        new JdbcTemplate(dataSource).update("UPDATE sp_tenant_metadata SET tenant = ? WHERE id = ?", " legacy ", id);

        final TenantMetaData metaData = asFreshTenant("LEGACY", systemManagement::getTenantMetadataWithoutDetails);
        assertThat(metaData.getId()).isEqualTo(id);
        assertThat(metaData.getTenant()).isEqualTo("LEGACY");
        assertThat(Tenants.tenants()).containsOnlyOnce("LEGACY");
    }

    /**
     * Verifies that deleting a tenant by a trimmed / case variant deletes it.
     */
    @Test
    void deleteTenantByTrimmedCaseVariant() {
        asFreshTenant("TODELETE", systemManagement::getTenantMetadata);

        systemManagement.deleteTenant(" ToDelete ");

        assertThat(Tenants.tenants()).doesNotContain("TODELETE");
    }

    /**
     * Verifies that a delete deletes the tenant and its data and that the tenant is initialized again on the next access.
     */
    @Test
    void deleteTenant() {
        final String tenant = "DELETE";
        SecurityContextSwitch.runAs(withTenantAndUserAndAllPermissions(tenant, "bumlux"),
                () -> testdataFactory.createTarget("target_of_" + tenant));

        systemManagement.deleteTenant(tenant);

        assertThat(tenantMetaDataRepository.findByTenant(tenant)).isNull();
        assertThat(count(tenant, targetRepository::count)).isZero();
        assertThat(count(tenant, softwareModuleTypeRepository::count)).isZero();
        // initialized again
        assertThat(asFreshTenant(tenant, () -> softwareModuleTypeManagement.findByKey(Constants.SMT_DEFAULT_OS_KEY))).isPresent();
    }

    private static long count(final String tenant, final Supplier<Long> count) {
        return asFreshTenant(tenant, count);
    }

    // the tenant isn't initialized by the test framework
    private static <T> T asFreshTenant(final String tenant, final Supplier<T> supplier) {
        final WithUser user = withTenantAndUser(tenant, "bumlux", new String[] { SpRole.TENANT_ADMIN }, false, false);
        return SecurityContextSwitch.getAs(user, supplier);
    }

    private void createTestTenantsForSystemStatistics(final int tenants, final int artifactSize, final int targets, final int updates) {
        final byte[] random = new byte[artifactSize];
        RND.nextBytes(random);

        for (int i = 0; i < tenants; i++) {
            final String tenantname = "TENANT" + i;
            SecurityContextSwitch.getAs(
                    withTenantAndUser(tenantname, "bumlux", new String[] { SpRole.SYSTEM_ROLE }, true, true),
                    () -> {
                        systemManagement.getTenantMetadataWithoutDetails();
                        if (artifactSize > 0) {
                            createTestArtifact(random);
                            createDeletedTestArtifact(random);
                        }
                        if (targets > 0) {
                            final List<Target> createdTargets = createTestTargets(targets);
                            if (updates > 0) {
                                for (int x = 0; x < updates; x++) {
                                    final DistributionSet ds = testdataFactory
                                            .createDistributionSet("to be deployed" + x, true);

                                    assignDistributionSet(ds, createdTargets);
                                }
                            }
                        }

                        return null;
                    });
        }
    }

    private List<Target> createTestTargets(final int targets) {
        return testdataFactory.createTargets(targets, "testTargetOfTenant", "testTargetOfTenant");
    }

    private void createTestArtifact(final byte[] random) {
        final SoftwareModule sm = testdataFactory.createSoftwareModuleOs();

        artifactManagement.create(
                new ArtifactUpload(new ByteArrayInputStream(random), null, random.length, null, sm.getId(), "file1", false));
    }

    private void createDeletedTestArtifact(final byte[] random) {
        final DistributionSet ds = testdataFactory.createDistributionSet("deleted garbage", true);
        ds.getModules().forEach(module -> {
            artifactManagement.create(
                    new ArtifactUpload(new ByteArrayInputStream(random), null, random.length, null, module.getId(), "file1", false));
            softwareModuleManagement.delete(module.getId());
        });
    }
}
