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

import java.io.Serial;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;

import com.vaadin.flow.component.ClientCallable;
import com.vaadin.flow.component.dependency.JsModule;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.spring.security.AuthenticationContext;
import feign.FeignException;
import org.eclipse.hawkbit.mgmt.json.model.PagedList;
import org.eclipse.hawkbit.mgmt.json.model.distributionset.MgmtDistributionSet;
import org.eclipse.hawkbit.mgmt.json.model.target.MgmtTarget;
import org.eclipse.hawkbit.ui.HawkbitMgmtClient;
import tools.jackson.databind.node.JsonNodeFactory;

/** Raw target filter with bounded lookups for value completion. */
@JsModule("./target-filter-completion.js")
public final class TargetFilterTextField extends TextField {

    @Serial
    private static final long serialVersionUID = 1L;
    private static final int SUGGESTION_LIMIT = 20;
    private static final Map<String, String> LOOKUP_FIELDS = Map.of(
            "name", "name", "controllerid", "controllerid",
            "assignedds.name", "name", "installedds.name", "name",
            "assignedds.version", "version", "installedds.version", "version");

    private final transient HawkbitMgmtClient client;
    private final transient AuthenticationContext authenticationContext;
    private transient BiFunction<String, Boolean, String> listener;

    public TargetFilterTextField(final HawkbitMgmtClient client, final AuthenticationContext authenticationContext) {
        super("Raw Filter", "<raw filter>");
        this.client = client;
        this.authenticationContext = authenticationContext;
        setWidthFull();
        setValueChangeMode(ValueChangeMode.EAGER);
        setHelperText("Example: updateStatus==PENDING and name==gateway*");
        addAttachListener(_ -> {
            final var fields = JsonNodeFactory.instance.arrayNode();
            LOOKUP_FIELDS.keySet().forEach(fields::add);
            getElement().executeJs("window.hawkbitTargetFilterCompletion(this, $0, $1)", fields, SUGGESTION_LIMIT);
        });
    }

    public void onFilter(final BiFunction<String, Boolean, String> listener) {
        this.listener = listener;
    }

    public void search() {
        getElement().executeJs("this.applyTargetFilter?.()");
    }

    @ClientCallable
    public String applyFilter(final String value, final boolean explicit) {
        if (listener == null || value == null || !Objects.equals(value, getValue())) {
            return "The filter changed. Try again.";
        }
        return listener.apply(value.isBlank() ? null : value, explicit);
    }

    @ClientCallable
    public List<String> suggestValues(final String field, final String prefix) {
        if (field == null || prefix == null || prefix.length() < 2 || prefix.length() > 100
                || prefix.chars().anyMatch(Character::isISOControl)) {
            return List.of();
        }
        final String normalized = field.toLowerCase(Locale.ROOT);
        final String queryField = LOOKUP_FIELDS.get(normalized);
        if (queryField == null) {
            return List.of();
        }
        // A trailing backslash would escape the prefix wildcard. Compare the full prefix locally instead.
        final String query = queryField + "==\"" + escapeLookup(prefix.replaceFirst("\\\\+$", "")) + "*\"";
        try {
            if (normalized.equals("name") || normalized.equals("controllerid")) {
                final PagedList<MgmtTarget> page = client.searchTargetsInline(query, 0, SUGGESTION_LIMIT, null);
                return matchingValues(page, normalized.equals("name") ? MgmtTarget::getName : MgmtTarget::getControllerId, prefix);
            }
            if (!authenticationContext.hasRole("DISTRIBUTION_SET_READ")) {
                return List.of();
            }
            final PagedList<MgmtDistributionSet> page = client.searchDistributionSetsInline(query, SUGGESTION_LIMIT);
            return matchingValues(page, queryField.equals("name") ? MgmtDistributionSet::getName : MgmtDistributionSet::getVersion, prefix);
        } catch (final FeignException _) {
            return List.of();
        }
    }

    private static String escapeLookup(final String value) {
        return value.replace("\\", "\\\\").replace("*", "\\\\*").replace("\"", "\\\"");
    }

    private static <T> List<String> matchingValues(final PagedList<T> page, final Function<T, String> value,
            final String prefix) {
        return page == null ? List.of() : page.getContent().stream().map(value)
                .filter(item -> item != null && item.regionMatches(true, 0, prefix, 0, prefix.length())).distinct().toList();
    }
}
