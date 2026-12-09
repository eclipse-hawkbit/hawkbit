/**
 * Copyright (c) 2026 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Feature: Unit Tests - Tenancy<br/>
 * Story: Tenant id validation and normalization
 */
class TenantsTest {

    /**
     * Validates the tenant format.
     */
    @Test
    void isValid() {
        List.of("VALID-TENANT-000", "VALIDTENANT001", "_VALID-TENANT_002", "_valid_-tenant003_", "ValidTenant004", "acme.com",
                        "-VALID--TENANT~005-", "...", "A".repeat(Tenants.MAX_LENGTH))
                .forEach(tenant -> assertThat(Tenants.isValid(tenant)).as(tenant).isTrue());
        List.of("INVALID-TENANT-005\uFEFF", "INVALID-TENANT-008 ", "INVALID TENANT009", "INVALID/TENANT010", "INVALID%41TENANT011",
                        "INVALID;TENANT012", ".", "..", "", "A".repeat(Tenants.MAX_LENGTH + 1))
                .forEach(tenant -> assertThat(Tenants.isValid(tenant)).as(tenant).isFalse());
        assertThat(Tenants.isValid(null)).isFalse();
    }

    /**
     * Normalizes the tenant to trimmed upper case and rejects blank tenants.
     */
    @Test
    void normalize() {
        assertThat(Tenants.normalize(" Acme.com ")).isEqualTo("ACME.COM");
        assertThatIllegalArgumentException().isThrownBy(() -> Tenants.normalize(" "));
    }

    /**
     * An invalid tenant doesn't exist, a valid one is checked by the provider normalized.
     */
    @Test
    void exists() {
        // the provider is global (static), so it is restored after the test
        final Tenants.Provider provider = (Tenants.Provider) ReflectionTestUtils.getField(Tenants.getInstance(), "provider");
        Tenants.getInstance().setProvider(() -> Set.of("ACME"));
        try {
            assertThat(Tenants.exists("acme")).isTrue();
            assertThat(Tenants.exists("other")).isFalse();
            assertThat(Tenants.exists("ac me")).isFalse();
        } finally {
            Tenants.getInstance().setProvider(provider);
        }
    }
}
