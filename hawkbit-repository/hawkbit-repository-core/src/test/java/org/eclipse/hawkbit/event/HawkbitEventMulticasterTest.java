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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.eclipse.hawkbit.repository.event.remote.RemoteTenantAwareEvent;
import org.eclipse.hawkbit.tenancy.TenantAwareCacheManager.CacheEvictEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.PayloadApplicationEvent;

/**
 * Feature: Unit Tests - Repository<br/>
 * Story: Event multicaster - hawkBit events asynchronous, other events synchronous
 */
class HawkbitEventMulticasterTest {

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
    }

    @Test
    void hawkbitEventsAreDeliveredWithTheExecutor() throws Exception {
        assertThat(listenerThread(new RemoteTenantAwareEvent("tenant", null))).isNotSameAs(Thread.currentThread());
        assertThat(listenerThread(new PayloadApplicationEvent<>(this, new CacheEvictEvent.Default("tenant", null, null))))
                .isNotSameAs(Thread.currentThread());
    }

    @Test
    void otherEventsAreDeliveredInThePublishingThread() throws Exception {
        assertThat(listenerThread(new ApplicationEvent(this) {})).isSameAs(Thread.currentThread());
        assertThat(listenerThread(new PayloadApplicationEvent<>(this, "payload"))).isSameAs(Thread.currentThread());
    }

    private Thread listenerThread(final ApplicationEvent event) throws Exception {
        final HawkbitEventMulticaster multicaster = new HawkbitEventMulticaster();
        multicaster.setTaskExecutor(executor);
        final CompletableFuture<Thread> listenerThread = new CompletableFuture<>();
        multicaster.addApplicationListener((ApplicationListener<ApplicationEvent>) _ -> listenerThread.complete(Thread.currentThread()));
        multicaster.multicastEvent(event);
        return listenerThread.get(10, TimeUnit.SECONDS);
    }
}
