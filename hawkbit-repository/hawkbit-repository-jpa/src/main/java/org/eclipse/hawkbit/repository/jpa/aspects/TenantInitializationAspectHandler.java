/**
 * Copyright (c) 2026 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.repository.jpa.aspects;

import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.eclipse.hawkbit.repository.jpa.management.JpaSystemManagement;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.Ordered;

/**
 * Initializes the current tenant ({@link JpaSystemManagement#ensureTenantInitialized()}) before any software module type or
 * distribution set type management call - the standard types are created on tenant initialization.
 */
@Aspect
public class TenantInitializationAspectHandler implements Ordered {

    private final ObjectProvider<JpaSystemManagement> systemManagement;

    public TenantInitializationAspectHandler(final ObjectProvider<JpaSystemManagement> systemManagement) {
        this.systemManagement = systemManagement;
    }

    @Before("(target(org.eclipse.hawkbit.repository.jpa.management.JpaSoftwareModuleTypeManagement) "
            + "|| target(org.eclipse.hawkbit.repository.jpa.management.JpaDistributionSetTypeManagement)) "
            + "&& execution(public * org.eclipse.hawkbit.repository..*Management.*(..))")
    public void ensureTenantInitialized() {
        systemManagement.getObject().ensureTenantInitialized();
    }

    // after the method security (so unauthorized calls don't initialize the tenant) and before the transaction
    @Override
    public int getOrder() {
        return 1000;
    }
}
