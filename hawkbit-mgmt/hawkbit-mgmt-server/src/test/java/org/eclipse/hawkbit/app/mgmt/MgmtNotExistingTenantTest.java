/**
 * Copyright (c) 2026 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.app.mgmt;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Set;

import org.eclipse.hawkbit.mgmt.rest.api.MgmtRestConstants;
import org.eclipse.hawkbit.tenancy.Tenants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Feature: Integration Test - Security<br/>
 * Story: Not existing tenant is inaccessible via Mgmt API
 */
@TestPropertySource(properties = {
        "hawkbit.security.user.existing.tenant=EXISTING",
        "hawkbit.security.user.existing.password={noop}" + MgmtNotExistingTenantTest.PASSWORD,
        "hawkbit.security.user.existing.roles[0]=TENANT_ADMIN",
        "hawkbit.security.user.notexisting.tenant=NOT_EXISTING",
        "hawkbit.security.user.notexisting.password={noop}" + MgmtNotExistingTenantTest.PASSWORD,
        "hawkbit.security.user.notexisting.roles[0]=TENANT_ADMIN" })
class MgmtNotExistingTenantTest extends AbstractSecurityTest {

    static final String PASSWORD = "secret";

    private static final String TARGETS = MgmtRestConstants.REST + "/v1/targets";

    // the provider is global (static), so it is replaced only for the test and restored after it
    private Tenants.Provider provider;

    @BeforeEach
    void setTestProvider() {
        provider = (Tenants.Provider) ReflectionTestUtils.getField(Tenants.getInstance(), "provider");
        Tenants.getInstance().setProvider(() -> Set.of("EXISTING"));
    }

    @AfterEach
    void restoreProvider() {
        Tenants.getInstance().setProvider(provider);
    }

    /**
     * Mgmt request of a user of a not existing tenant is unauthorized.
     */
    @Test
    void requestForNotExistingTenantIsUnauthorized() throws Exception {
        mvc.perform(get(TARGETS).header(HttpHeaders.AUTHORIZATION, basicAuth("existing"))).andExpect(status().isOk());
        mvc.perform(get(TARGETS).header(HttpHeaders.AUTHORIZATION, basicAuth("notexisting"))).andExpect(status().isUnauthorized());
    }

    private static String basicAuth(final String user) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + PASSWORD).getBytes(StandardCharsets.UTF_8));
    }
}
