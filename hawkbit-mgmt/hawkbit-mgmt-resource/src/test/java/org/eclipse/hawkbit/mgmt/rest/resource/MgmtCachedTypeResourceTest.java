/**
 * Copyright (c) 2026 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.mgmt.rest.resource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Set;

import org.eclipse.hawkbit.auth.SpRole;
import org.eclipse.hawkbit.mgmt.rest.api.MgmtDistributionSetTypeRestApi;
import org.eclipse.hawkbit.mgmt.rest.api.MgmtTargetTypeRestApi;
import org.eclipse.hawkbit.repository.DistributionSetTypeManagement;
import org.eclipse.hawkbit.repository.model.DistributionSetType;
import org.eclipse.hawkbit.repository.model.TargetType;
import org.eclipse.hawkbit.repository.test.util.WithUser;
import org.eclipse.hawkbit.rest.util.MockMvcResultPrinter;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

/**
 * Tests the type endpoints which return lazy relations of the types with the by-id type caches enabled (as in production, the
 * test defaults disable them). The cached types are detached, so their lazy relations can't be navigated out of a persistence
 * context with all JPA vendors (e.g. Hibernate without enable_lazy_load_no_trans).
 * <p/>
 * Feature: Component Tests - Management API<br/>
 * Story: Cached Types
 */
@TestPropertySource(properties = {
        "hawkbit.cache.JpaSoftwareModuleType.spec=maximumSize=1000",
        "hawkbit.cache.JpaDistributionSetType.spec=maximumSize=1000",
        "hawkbit.cache.JpaTargetType.spec=maximumSize=1000" })
class MgmtCachedTypeResourceTest extends AbstractManagementApiIntegrationTest {

    /**
     * GET compatible distribution set types of a target type which is in the by-id cache.
     */
    @Test
    @WithUser(authorities = SpRole.TENANT_ADMIN)
    void getCompatibleDistributionSetTypesOfCachedTargetType() throws Exception {
        final long typeId = testdataFactory.createTargetType("cachedTargetType", Set.of(standardDsType)).getId();
        waitForEvents(); // the created event evicts the cache asynchronously
        // warm the cache, the same instance is returned if the cache is really on
        final TargetType cached = targetTypeManagement.find(typeId).orElseThrow();
        assertThat(targetTypeManagement.find(typeId).orElseThrow()).isSameAs(cached);

        mvc.perform(get(MgmtTargetTypeRestApi.TARGETTYPES_V1 + "/{typeId}/" + MgmtTargetTypeRestApi.COMPATIBLEDISTRIBUTIONSETTYPES, typeId)
                        .accept(MediaType.APPLICATION_JSON))
                .andDo(MockMvcResultPrinter.print())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id", equalTo(standardDsType.getId().intValue())))
                .andExpect(jsonPath("$[0].key", equalTo(standardDsType.getKey())));
    }

    /**
     * GET mandatory and optional module types of a distribution set type which is in the by-id cache.
     */
    @Test
    @WithUser(authorities = SpRole.TENANT_ADMIN)
    void getModuleTypesOfCachedDistributionSetType() throws Exception {
        final long typeId = distributionSetTypeManagement.create(DistributionSetTypeManagement.Create.builder()
                        .key("cachedDsType").name("cachedDsType")
                        .mandatoryModuleTypes(Set.of(osType))
                        .optionalModuleTypes(Set.of(appType, runtimeType))
                        .build())
                .getId();
        waitForEvents(); // the created event evicts the cache asynchronously
        // warm the cache, the same instance is returned if the cache is really on
        final DistributionSetType cached = distributionSetTypeManagement.find(typeId).orElseThrow();
        assertThat(distributionSetTypeManagement.find(typeId).orElseThrow()).isSameAs(cached);

        final String typeEndpoint = MgmtDistributionSetTypeRestApi.DISTRIBUTIONSETTYPES_V1 + "/{typeId}/";
        mvc.perform(get(typeEndpoint + "mandatorymoduletypes", typeId).accept(MediaType.APPLICATION_JSON))
                .andDo(MockMvcResultPrinter.print())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].key", equalTo(osType.getKey())));
        mvc.perform(get(typeEndpoint + "optionalmoduletypes", typeId).accept(MediaType.APPLICATION_JSON))
                .andDo(MockMvcResultPrinter.print())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].key", containsInAnyOrder(appType.getKey(), runtimeType.getKey())));
    }
}
