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

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Static access to the tenants known to hawkBit, delegates to the {@link Provider} bean. Single place of the tenant id handling -
 * validation ({@link #isValid(String)}) and normalization ({@link #normalize(String)}).
 * <p/>
 * Note: the default provider (hawkBit repository) lists the tenants with tenant metadata. The tenant metadata is created
 * implicitly on the first access that needs it, so a tenant is listed only after that. To have a tenant listed as early as
 * possible, call (as a user of the tenant) <code>GET /{tenant}/rest/v1/system/configs</code> - it creates the tenant metadata.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
@SuppressWarnings("java:S6548") // singleton holder ensures static access to spring resources in some places
public final class Tenants {

    /**
     * Max tenant length (as stored)
     */
    public static final int MAX_LENGTH = 40;

    /**
     * The tenant must be a non-empty string of URI unreserved chars (RFC 3986: 0-9, A-Z, a-z, -, ., _, ~), but not a dot segment
     * (. or ..). So it could be used, not encoded, as a path segment (<code>/{tenant}/rest/**</code>) without restricting the existing
     * tenants (e.g. <code>acme.com</code>) more than needed. The dot segments are excluded as they are normalized in paths.
     */
    private static final Pattern TENANT_PATTERN = Pattern.compile("^(?!\\.{1,2}$)[a-zA-Z0-9._~-]+$");

    private static final Tenants SINGLETON = new Tenants();

    private Provider provider;

    public static Tenants getInstance() {
        return SINGLETON;
    }

    @Autowired
    public void setProvider(final Provider provider) {
        this.provider = provider;
    }

    /**
     * @return the tenants, e.g. to be processed by the schedulers
     */
    public static Set<String> tenants() {
        return provider().tenants();
    }

    /**
     * @param tenant the tenant, normalized before passed to the provider
     * @return <code>true</code> if the tenant is valid and exists - only existing tenants could access hawkBit
     */
    public static boolean exists(final String tenant) {
        if (!isValid(tenant)) {
            return false;
        }
        return provider().exists(normalize(tenant));
    }

    /**
     * Checks the tenant format - by the provider, or the default format check if there is no provider.
     *
     * @param tenant the tenant (as received, not normalized)
     * @return <code>true</code> if the tenant is valid
     */
    public static boolean isValid(final String tenant) {
        return SINGLETON.provider == null ? isValidDefault(tenant) : SINGLETON.provider.isValid(tenant);
    }

    /**
     * Normalizes the tenant - trimmed and upper-cased. The normalized tenant is the tenant identity.
     *
     * @param tenant the tenant
     * @return the normalized tenant
     * @throws IllegalArgumentException if the tenant is blank
     */
    public static String normalize(final String tenant) {
        final String normalizedTenant = tenant.trim().toUpperCase(Locale.ROOT);
        if (normalizedTenant.isEmpty()) {
            throw new IllegalArgumentException("Tenant must not be empty or blank");
        }
        return normalizedTenant;
    }

    private static boolean isValidDefault(final String tenant) {
        return tenant != null && tenant.length() <= MAX_LENGTH && TENANT_PATTERN.matcher(tenant).matches();
    }

    private static Provider provider() {
        if (SINGLETON.provider == null) {
            throw new IllegalStateException("Tenants provider is not set");
        }
        return SINGLETON.provider;
    }

    /**
     * Provides the tenants.
     */
    @FunctionalInterface
    public interface Provider {

        /**
         * @return the tenants (normalized)
         */
        Set<String> tenants();

        /**
         * Called on each device and management API access, so it has to be fast.
         *
         * @param tenant the tenant (valid and normalized)
         * @return <code>true</code> if the tenant exists, by default if it is one of the {@link #tenants()}
         */
        default boolean exists(final String tenant) {
            return tenants().contains(tenant);
        }

        /**
         * Called on each management API request before the authentication, so it has to be fast.
         *
         * @param tenant the tenant (as received, not normalized)
         * @return <code>true</code> if the tenant is valid, by default if it consists of up to {@link #MAX_LENGTH} URI unreserved chars
         *         and isn't a dot segment
         */
        default boolean isValid(final String tenant) {
            return isValidDefault(tenant);
        }
    }
}
