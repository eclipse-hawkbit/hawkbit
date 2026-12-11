/**
 * Copyright (c) 2023 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.ui;

import java.util.function.Supplier;

import feign.FeignException;
import lombok.Getter;
import org.eclipse.hawkbit.mgmt.json.model.PagedList;
import org.eclipse.hawkbit.mgmt.json.model.distributionset.MgmtDistributionSet;
import org.eclipse.hawkbit.mgmt.json.model.target.MgmtTarget;
import org.eclipse.hawkbit.mgmt.rest.api.MgmtActionRestApi;
import org.eclipse.hawkbit.mgmt.rest.api.MgmtAutoAssignmentRestApi;
import org.eclipse.hawkbit.mgmt.rest.api.MgmtDistributionSetRestApi;
import org.eclipse.hawkbit.mgmt.rest.api.MgmtDistributionSetTagRestApi;
import org.eclipse.hawkbit.mgmt.rest.api.MgmtDistributionSetTypeRestApi;
import org.eclipse.hawkbit.mgmt.rest.api.MgmtRolloutRestApi;
import org.eclipse.hawkbit.mgmt.rest.api.MgmtSoftwareModuleRestApi;
import org.eclipse.hawkbit.mgmt.rest.api.MgmtSoftwareModuleTypeRestApi;
import org.eclipse.hawkbit.mgmt.rest.api.MgmtTargetFilterQueryRestApi;
import org.eclipse.hawkbit.mgmt.rest.api.MgmtTargetRestApi;
import org.eclipse.hawkbit.mgmt.rest.api.MgmtTargetTagRestApi;
import org.eclipse.hawkbit.mgmt.rest.api.MgmtTargetTypeRestApi;
import org.eclipse.hawkbit.mgmt.rest.api.MgmtTenantManagementRestApi;
import org.eclipse.hawkbit.sdk.HawkbitClient;
import org.eclipse.hawkbit.sdk.Tenant;
import org.springframework.http.ResponseEntity;

@Getter
public class HawkbitMgmtClient {

    private static final ThreadLocal<Boolean> INLINE_SEARCH = new ThreadLocal<>();

    private final Tenant tenant;
    private final HawkbitClient hawkbitClient;

    private final MgmtSoftwareModuleRestApi softwareModuleRestApi;
    private final MgmtSoftwareModuleTypeRestApi softwareModuleTypeRestApi;
    private final MgmtDistributionSetRestApi distributionSetRestApi;
    private final MgmtDistributionSetTypeRestApi distributionSetTypeRestApi;
    private final MgmtDistributionSetTagRestApi distributionSetTagRestApi;
    private final MgmtTargetRestApi targetRestApi;
    private final MgmtTargetTypeRestApi targetTypeRestApi;
    private final MgmtTargetTagRestApi targetTagRestApi;
    private final MgmtTargetFilterQueryRestApi targetFilterQueryRestApi;
    private final MgmtAutoAssignmentRestApi autoAssignmentRestApi;
    private final MgmtRolloutRestApi rolloutRestApi;
    private final MgmtTenantManagementRestApi tenantManagementRestApi;
    private final MgmtActionRestApi actionRestApi;

    public HawkbitMgmtClient(final Tenant tenant, final HawkbitClient hawkbitClient) {
        this.tenant = tenant;
        this.hawkbitClient = hawkbitClient;

        softwareModuleRestApi = service(MgmtSoftwareModuleRestApi.class);
        softwareModuleTypeRestApi = service(MgmtSoftwareModuleTypeRestApi.class);
        distributionSetRestApi = service(MgmtDistributionSetRestApi.class);
        distributionSetTypeRestApi = service(MgmtDistributionSetTypeRestApi.class);
        distributionSetTagRestApi = service(MgmtDistributionSetTagRestApi.class);
        targetRestApi = service(MgmtTargetRestApi.class);
        targetTypeRestApi = service(MgmtTargetTypeRestApi.class);
        targetTagRestApi = service(MgmtTargetTagRestApi.class);
        targetFilterQueryRestApi = service(MgmtTargetFilterQueryRestApi.class);
        autoAssignmentRestApi = service(MgmtAutoAssignmentRestApi.class);
        rolloutRestApi = service(MgmtRolloutRestApi.class);
        tenantManagementRestApi = service(MgmtTenantManagementRestApi.class);
        actionRestApi = service(MgmtActionRestApi.class);
    }

    /** Returns target search results and lets the caller handle any API error. */
    public PagedList<MgmtTarget> searchTargetsInline(final String filter, final int offset, final int limit, final String sort) {
        return inlineSearch(() -> targetRestApi.getTargets(filter, offset, limit, sort).getBody());
    }

    /** Returns distribution set suggestions and lets the caller handle any API error. */
    public PagedList<MgmtDistributionSet> searchDistributionSetsInline(final String filter, final int limit) {
        return inlineSearch(() -> distributionSetRestApi.getDistributionSets(filter, 0, limit, null, null).getBody());
    }

    static boolean shouldNotifyOnError() {
        return !Boolean.TRUE.equals(INLINE_SEARCH.get());
    }

    private static <T> T inlineSearch(final Supplier<T> search) {
        if (!shouldNotifyOnError()) {
            return search.get();
        }
        // Feign calls the error decoder on the same thread for these synchronous reads.
        INLINE_SEARCH.set(true);
        try {
            return search.get();
        } finally {
            INLINE_SEARCH.remove();
        }
    }

    public boolean hasSoftwareModulesRead() {
        return hasRead(() -> softwareModuleRestApi.getSoftwareModule(-1L));
    }

    public boolean hasRolloutRead() {
        return hasRead(() -> rolloutRestApi.getRollout(-1L));
    }

    public boolean hasRolloutApprove() {
        return hasRead(() -> rolloutRestApi.approve(-1L, null));
    }

    public boolean hasDistributionSetRead() {
        return hasRead(() -> distributionSetRestApi.getDistributionSet(-1L));
    }

    public boolean hasTargetRead() {
        return hasRead(() -> targetRestApi.getTarget("_#ETE$ER"));
    }

    public boolean hasConfigRead() {
        return hasRead(() -> tenantManagementRestApi.getTenantConfigurationValue("_#ETE$ER"));
    }

    public boolean hasAutoAssignmentRead() {
        return hasRead(() -> autoAssignmentRestApi.getAutoAssignment(-1L));
    }

    public boolean hasAutoAssignmentApprove() {
        return hasRead(() -> autoAssignmentRestApi.approve(-1L, null));
    }

    private boolean hasRead(final Supplier<ResponseEntity<?>> doCall) {
        try {
            final int statusCode = doCall.get().getStatusCode().value();
            return statusCode != 401 && statusCode != 403;
        } catch (final FeignException e) {
            return !(e instanceof FeignException.Unauthorized) && !(e instanceof FeignException.Forbidden);
        }
    }

    private <T> T service(final Class<T> serviceType) {
        return hawkbitClient.mgmtService(serviceType, tenant);
    }
}
