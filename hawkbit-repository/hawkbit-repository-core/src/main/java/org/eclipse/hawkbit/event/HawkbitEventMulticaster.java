/**
 * Copyright (c) 2026 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.event;

import org.eclipse.hawkbit.repository.event.remote.AbstractRemoteEvent;
import org.eclipse.hawkbit.tenancy.TenantAwareCacheManager.CacheEvictEvent;
import org.springframework.context.ApplicationEvent;
import org.springframework.context.PayloadApplicationEvent;
import org.springframework.context.event.SimpleApplicationEventMulticaster;
import org.springframework.core.ResolvableType;

/**
 * Event multicaster that calls the listeners of hawkBit events with the {@link #setTaskExecutor task executor} (asynchronously, if set)
 * and the listeners of all other (e.g. Spring, Spring Boot) events in the publishing thread - the default synchronous delivery
 * the framework listeners expect (e.g. {@code local.server.port} set before the context refresh completes).
 */
public class HawkbitEventMulticaster extends SimpleApplicationEventMulticaster {

    @Override
    public void multicastEvent(final ApplicationEvent event, final ResolvableType eventType) {
        if (isHawkbitEvent(event)) {
            super.multicastEvent(event, eventType);
        } else {
            final ResolvableType type = eventType == null ? ResolvableType.forInstance(event) : eventType;
            getApplicationListeners(event, type).forEach(listener -> invokeListener(listener, event));
        }
    }

    private static boolean isHawkbitEvent(final ApplicationEvent event) {
        return event instanceof AbstractRemoteEvent
                || (event instanceof PayloadApplicationEvent<?> payloadEvent && payloadEvent.getPayload() instanceof CacheEvictEvent);
    }
}
