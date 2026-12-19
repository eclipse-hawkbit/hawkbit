/**
 * Copyright (c) 2026 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.eclipse.hawkbit.mgmt.json.model.PagedList;
import org.eclipse.hawkbit.mgmt.rest.api.MgmtTargetRestApi;
import org.eclipse.hawkbit.sdk.HawkbitClient;
import org.eclipse.hawkbit.sdk.Tenant;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

/**
 * Feature: Unit Tests - Management API Client<br/>
 * Story: An inline search error does not suppress notifications for subsequent requests.
 */
class HawkbitMgmtClientTest {

    @Test
    void restoresNotificationsAfterInlineSearchFails() {
        final Tenant tenant = mock(Tenant.class);
        final HawkbitClient sdk = mock(HawkbitClient.class);
        final MgmtTargetRestApi api = mock(MgmtTargetRestApi.class);
        when(sdk.mgmtService(MgmtTargetRestApi.class, tenant)).thenReturn(api);
        final HawkbitMgmtClient client = new HawkbitMgmtClient(tenant, sdk);
        final IllegalStateException failure = new IllegalStateException("Request failed");
        when(api.getTargets("invalid", 0, 20, null)).thenAnswer(_ -> {
            assertThat(HawkbitMgmtClient.shouldNotifyOnError()).isFalse();
            throw failure;
        });
        when(api.getTargets(null, 0, 20, null)).thenAnswer(_ -> {
            assertThat(HawkbitMgmtClient.shouldNotifyOnError()).isTrue();
            return ResponseEntity.ok(new PagedList<>(List.of(), 0));
        });

        assertThatThrownBy(() -> client.searchTargetsInline("invalid", 0, 20, null)).isSameAs(failure);
        client.getTargetRestApi().getTargets(null, 0, 20, null);
    }
}
