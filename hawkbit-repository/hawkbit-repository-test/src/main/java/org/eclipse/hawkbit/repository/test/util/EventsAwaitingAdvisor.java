/**
 * Copyright (c) 2026 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.repository.test.util;

import java.time.Duration;

import lombok.extern.slf4j.Slf4j;
import org.aopalliance.intercept.MethodInterceptor;
import org.awaitility.core.ConditionTimeoutException;
import org.springframework.aop.support.ComposablePointcut;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.core.Ordered;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.ClassUtils;

/**
 * Makes the tests deterministic regarding the asynchronously processed events: after a service ({@code *Management}) call
 * returns, waits until the events it published (after the commit) are processed, e.g. a cache evict of a created entity.
 * <p>
 * An outer advice (before the transaction one), so the transaction of the call is completed. Doesn't wait within a
 * transaction (the events are published after its commit) or in a task of the executor (it would wait for itself).
 * <p>
 * A plain advisor, not an AspectJ aspect - the AspectJ pointcuts don't match the bridge methods of the generic services
 * (e.g. {@code create}).
 */
@Slf4j
public class EventsAwaitingAdvisor extends DefaultPointcutAdvisor {

    private static final String SERVICES_PACKAGE = "org.eclipse.hawkbit.repository";
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    public EventsAwaitingAdvisor(final PendingTasksTrackingExecutor executor) {
        super(new ComposablePointcut(EventsAwaitingAdvisor::isService), (MethodInterceptor) invocation -> {
            try {
                return invocation.proceed();
            } finally {
                awaitEvents(executor);
            }
        });
        setOrder(Ordered.HIGHEST_PRECEDENCE + 1); // after the ExposeInvocationInterceptor (HIGHEST_PRECEDENCE)
    }

    private static boolean isService(final Class<?> clazz) {
        return ClassUtils.getAllInterfacesForClassAsSet(clazz).stream()
                .anyMatch(i -> SERVICES_PACKAGE.equals(i.getPackageName()) && i.getSimpleName().endsWith("Management"));
    }

    private static void awaitEvents(final PendingTasksTrackingExecutor executor) {
        if (TransactionSynchronizationManager.isActualTransactionActive() || executor.isRunningTask()) {
            return;
        }
        try {
            executor.awaitIdle(TIMEOUT);
        } catch (final ConditionTimeoutException e) {
            // e.g. a listener blocked by the test - continue as without waiting
            log.warn("Events not processed within {}: {}", TIMEOUT, e.getMessage());
        }
    }
}
