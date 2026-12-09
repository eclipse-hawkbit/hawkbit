/**
 * Copyright (c) 2015 Bosch Software Innovations GmbH and others
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.repository;

import jakarta.validation.constraints.NotNull;

import org.eclipse.hawkbit.auth.SpPermission;
import org.eclipse.hawkbit.auth.SpringEvalExpressions;
import org.eclipse.hawkbit.context.AccessContext;
import org.eclipse.hawkbit.repository.model.TenantMetaData;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * Central system management operations of the update server.
 */
public interface SystemManagement {

    /**
     * Returns the {@link TenantMetaData} of {@link AccessContext#tenant()}. If the tenant is not yet initialized, initializes it -
     * creates its tenant metadata and the standard software module types (os and app) and distribution set types.
     *
     * @return {@link TenantMetaData} of {@link AccessContext#tenant()}
     */
    @PreAuthorize("hasAuthority('" + SpPermission.READ_DISTRIBUTION_SET + "')" + " or " + "hasAuthority('READ_" + SpPermission.TARGET + "')" + " or " + "hasAuthority('READ_" + SpPermission.TENANT_CONFIGURATION + "')" + " or " + SpringEvalExpressions.IS_CONTROLLER)
    TenantMetaData getTenantMetadata();

    /**
     * Same as {@link #getTenantMetadata()} but without details ({@link TenantMetaData#getDefaultDsType()}).
     *
     * @return {@link TenantMetaData} of {@link AccessContext#tenant()} without details
     */
    @PreAuthorize("hasAuthority('" + SpPermission.READ_DISTRIBUTION_SET + "')" + " or " + "hasAuthority('READ_" + SpPermission.TARGET + "')" + " or " + "hasAuthority('READ_" + SpPermission.TENANT_CONFIGURATION + "')" + " or " + SpringEvalExpressions.IS_CONTROLLER)
    TenantMetaData getTenantMetadataWithoutDetails();

    /**
     * Update call for {@link TenantMetaData} of the current tenant.
     *
     * @param defaultDsType to update
     * @return updated {@link TenantMetaData} entity
     */
    @PreAuthorize("hasAuthority('UPDATE_" + SpPermission.TENANT_CONFIGURATION + "')")
    TenantMetaData updateTenantMetadata(long defaultDsType);

    /**
     * Deletes immediately all data related to a given tenant.
     *
     * @param tenant to delete
     */
    @PreAuthorize(SpringEvalExpressions.IS_SYSTEM_CODE)
    void deleteTenant(@NotNull String tenant);
}
