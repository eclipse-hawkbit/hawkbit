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

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

/**
 * Feature: Unit Tests - hawkBit UI<br/>
 * Story: Building RSQL queries from the filter fields
 */
class FilterTest {

    /**
     * Values with whitespace are quoted, otherwise the query is not a valid RSQL
     */
    @Test
    void quoteValuesWithWhitespace() {
        assertThat(Filter.filter(Map.of("name", Optional.of("*Gateway 01*")))).isEqualTo("name==\"*Gateway 01*\"");
        assertThat(Filter.filter(Map.of("name", "Gateway 01"))).isEqualTo("name==\"Gateway 01\"");
        assertThat(Filter.filter(Map.of("targettype.name", List.of("Edge Gateway", "Sensor"))))
                .isEqualTo("(targettype.name==\"Edge Gateway\",targettype.name==\"Sensor\")");
        assertThat(Filter.filter(Map.of(List.of("controllerid", "name"), Optional.of("*Gateway 01*"))))
                .isEqualTo("(controllerid==\"*Gateway 01*\" or name==\"*Gateway 01*\")");
    }

    /**
     * Quotes and backslashes in the values are escaped. So, an escaped wildcard (\*) is still a literal '*' for the server
     */
    @Test
    void escapeQuotesAndBackslashes() {
        assertThat(Filter.filter(Map.of("name", "say \"hi\""))).isEqualTo("name==\"say \\\"hi\\\"\"");
        assertThat(Filter.filter(Map.of("name", "a\\*b"))).isEqualTo("name==\"a\\\\*b\"");
    }

    /**
     * Empty values are skipped
     */
    @Test
    void skipEmptyValues() {
        assertThat(Filter.filter(Map.of("name", Optional.empty(), "type", List.of()))).isNull();
        assertThat(Filter.filter(Map.of("name", Optional.empty(), "type", List.of("os")))).isEqualTo("(type==\"os\")");
    }
}
