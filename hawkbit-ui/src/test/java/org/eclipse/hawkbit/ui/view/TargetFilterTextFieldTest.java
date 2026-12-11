/**
 * Copyright (c) 2026 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.ui.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import com.vaadin.flow.spring.security.AuthenticationContext;
import org.eclipse.hawkbit.mgmt.json.model.PagedList;
import org.eclipse.hawkbit.mgmt.json.model.target.MgmtTarget;
import org.eclipse.hawkbit.ui.HawkbitMgmtClient;
import org.junit.jupiter.api.Test;

/**
 * Feature: Unit Tests - Target Filter Completion<br/>
 * Story: Suggestions use bounded searches and respect distribution-set permissions.
 */
class TargetFilterTextFieldTest {

    @Test
    void suggestsTargetNamesAndEscapesPrefixWildcardsAndQuotes() {
        final HawkbitMgmtClient client = mock(HawkbitMgmtClient.class);
        final MgmtTarget target = new MgmtTarget();
        target.setName("alpha");
        when(client.searchTargetsInline("name==\"al*\"", 0, 20, null))
                .thenReturn(new PagedList<>(List.of(target), 1));
        when(client.searchTargetsInline("name==\"a\\\"\\\\**\"", 0, 20, null))
                .thenReturn(new PagedList<>(List.of(), 0));
        final TargetFilterTextField field = new TargetFilterTextField(client, mock(AuthenticationContext.class));

        assertThat(field.suggestValues("name", "al")).containsExactly("alpha");
        assertThat(field.suggestValues("name", "a\"*")).isEmpty();
        verify(client).searchTargetsInline("name==\"al*\"", 0, 20, null);
        verify(client).searchTargetsInline("name==\"a\\\"\\\\**\"", 0, 20, null);
    }

    @Test
    void distributionSetLookupRequiresReadPermission() {
        final HawkbitMgmtClient client = mock(HawkbitMgmtClient.class);
        final AuthenticationContext authenticationContext = mock(AuthenticationContext.class);
        final TargetFilterTextField field = new TargetFilterTextField(client, authenticationContext);
        assertThat(field.suggestValues("assignedDS.name", "ab")).isEmpty();
        verifyNoInteractions(client);

        when(authenticationContext.hasRole("DISTRIBUTION_SET_READ")).thenReturn(true);
        field.suggestValues("installedDS.version", "1.");
        verify(client).searchDistributionSetsInline("version==\"1.*\"", 20);
    }
}
