/**
 * Copyright (c) 2026 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.ui.view.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.data.provider.Query;
import org.junit.jupiter.api.Test;

/**
 * Feature: Unit Tests - Selection Grid<br/>
 * Story: Preview keeps the last successful results and reuses the first page of a new filter.
 */
class SelectionGridTest {

    @Test
    void appliesOnlyAfterFetchingAndReusesFirstPage() {
        final List<Integer> fetchedOffsets = new ArrayList<>();
        final SelectionGrid<String, String> grid = new SelectionGrid<>(
                new SelectionGrid.EntityRepresentation<>(String.class, value -> value) {

                    @Override
                    protected void addColumns(final Grid<String> grid) {
                    }
                }, (query, filter) -> {
            fetchedOffsets.add(query.getOffset());
            return filter == null ? Stream.of("previous") : Stream.of("third");
        });
        grid.setPageSize(2);

        assertThatThrownBy(() -> grid.applyRsqlFilter("invalid", _ -> {
            throw new IllegalArgumentException("Invalid filter");
        })).isInstanceOf(IllegalArgumentException.class);
        assertThat(grid.getDataProvider().fetch(new Query<>())).containsExactly("previous");

        grid.applyRsqlFilter("name==target", query -> {
            fetchedOffsets.add(query.getOffset());
            return Stream.of("first", "second");
        });
        assertThat(grid.getDataProvider().fetch(new Query<>(0, 3, List.of(), null, null)))
                .containsExactly("first", "second", "third");
        assertThat(fetchedOffsets).containsExactly(0, 0, 2);
    }
}
