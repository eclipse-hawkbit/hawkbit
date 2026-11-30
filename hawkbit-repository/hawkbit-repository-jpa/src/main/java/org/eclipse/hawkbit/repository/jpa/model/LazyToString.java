/**
 * Copyright (c) 2026 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.repository.jpa.model;

import java.util.function.Supplier;

import jakarta.persistence.Persistence;
import jakarta.persistence.PersistenceUtil;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * toString support for lazy entity attributes: a lazy attribute is printed if it is already loaded, otherwise a marker is
 * printed. Reading a not loaded attribute would load it (an extra query just for logging) or, for a detached entity, fail
 * with a LazyInitializationException (Hibernate).
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class LazyToString {

    static final String NOT_LOADED = "<not loaded>";

    private static final PersistenceUtil PERSISTENCE_UTIL = Persistence.getPersistenceUtil();

    /**
     * Returns the attribute value if loaded, otherwise {@link #NOT_LOADED}.
     *
     * @param entity the entity owning the attribute
     * @param attribute the attribute name
     * @param value supplies the value - called only if loaded, since with bytecode enhancement (Hibernate) even a direct field
     *         read of a not loaded attribute loads it
     * @return the attribute value or {@link #NOT_LOADED}
     */
    static Object ifLoaded(final Object entity, final String attribute, final Supplier<?> value) {
        return PERSISTENCE_UTIL.isLoaded(entity, attribute) ? value.get() : NOT_LOADED;
    }
}
