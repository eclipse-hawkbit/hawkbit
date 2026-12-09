/**
 * Copyright (c) 2026 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.context;

import java.io.Serial;
import java.io.Serializable;

import lombok.Value;
import lombok.experimental.NonFinal;
import org.eclipse.hawkbit.tenancy.Tenants;

/**
 * Represent an actor in the scope of the tenant
 */
@Value
@NonFinal
public class Principal implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    // always trimmed and upper case
    String tenant;
    String actor;

    // Creates a principal, normalizing the tenant to upper case.
    public Principal(final String tenant, final String actor) {
        this.tenant = tenant == null ? null : Tenants.normalize(tenant);
        this.actor = actor;
    }
}
