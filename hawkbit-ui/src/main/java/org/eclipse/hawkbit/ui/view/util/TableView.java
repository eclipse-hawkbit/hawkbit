/**
 * Copyright (c) 2023 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.ui.view.util;

import java.io.Serial;
import java.util.concurrent.CompletionStage;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Stream;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.splitlayout.SplitLayout;
import com.vaadin.flow.data.provider.Query;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import com.vaadin.flow.function.SerializableFunction;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.Location;
import com.vaadin.flow.router.NavigationTrigger;
import com.vaadin.flow.theme.lumo.LumoUtility;
import org.eclipse.hawkbit.ui.view.Constants;

@SuppressWarnings("java:S119") // better readability
public class TableView<T, ID> extends Div implements Constants, BeforeEnterObserver {

    @Serial
    private static final long serialVersionUID = 1L;

    private static final String COLOR = "color";
    private static final String VAR_LUMO_SECONDARY_TEXT_COLOR = "var(--lumo-secondary-text-color)";
    private static final String VAR_LUMO_PRIMARY_COLOR = "var(--lumo-primary-color)";
    private static final int DEFAULT_OPEN_POSITION_SIZE = 50;
    private static final String QUERY_PARAM_FILTER = "q";
    private static final String NO_SPLITTER = "no-splitter";

    protected SelectionGrid<T, ID> selectionGrid;
    private final Filter filter;
    private final VerticalLayout gridLayout;
    protected final HorizontalLayout controlsLayout;
    private final SplitLayout splitLayout;
    private final Div detailsPanel;

    public TableView(
            final Filter.Rsql rsql,
            final SelectionGrid.EntityRepresentation<T, ID> entityRepresentation,
            final BiFunction<Query<T, Void>, String, Stream<T>> queryFn,
            final Function<SelectionGrid<T, ID>, CompletionStage<Void>> addHandler,
            final Function<SelectionGrid<T, ID>, CompletionStage<Void>> removeHandler) {
        this(rsql, null, entityRepresentation, queryFn, addHandler, removeHandler, null);
    }

    public TableView(
            final Filter.Rsql rsql, final Filter.Rsql alternativeRsql,
            final SelectionGrid.EntityRepresentation<T, ID> entityRepresentation,
            final BiFunction<Query<T, Void>, String, Stream<T>> queryFn,
            final Function<SelectionGrid<T, ID>, CompletionStage<Void>> addHandler,
            final Function<SelectionGrid<T, ID>, CompletionStage<Void>> removeHandler,
            final Function<T, Component> detailsButtonHandler) {
        this(rsql, alternativeRsql, entityRepresentation, queryFn, addHandler, removeHandler, detailsButtonHandler,
                SplitLayout.Orientation.HORIZONTAL);
    }

    @SuppressWarnings("java:S107")
    public TableView(
            final Filter.Rsql rsql, final Filter.Rsql alternativeRsql,
            final SelectionGrid.EntityRepresentation<T, ID> entityRepresentation,
            final BiFunction<Query<T, Void>, String, Stream<T>> queryFn,
            final Function<SelectionGrid<T, ID>, CompletionStage<Void>> addHandler,
            final Function<SelectionGrid<T, ID>, CompletionStage<Void>> removeHandler,
            final Function<T, Component> detailsButtonHandler,
            final SplitLayout.Orientation detailsOrientation) {
        this(rsql, alternativeRsql, entityRepresentation, queryFn, addHandler, removeHandler, detailsButtonHandler,
                detailsOrientation, null);
    }

    // this-escape: base class for views, the layout is built in the constructor by calling inherited component methods
    @SuppressWarnings({ "java:S107", "this-escape" })
    public TableView(
            final Filter.Rsql rsql, final Filter.Rsql alternativeRsql,
            final SelectionGrid.EntityRepresentation<T, ID> entityRepresentation,
            final BiFunction<Query<T, Void>, String, Stream<T>> queryFn,
            final Function<SelectionGrid<T, ID>, CompletionStage<Void>> addHandler,
            final Function<SelectionGrid<T, ID>, CompletionStage<Void>> removeHandler,
            final Function<T, Component> detailsButtonHandler,
            final SplitLayout.Orientation detailsOrientation,
            final Function<T, CompletionStage<Void>> editHandler) {
        selectionGrid = new SelectionGrid<>(entityRepresentation, queryFn);
        selectionGrid.setSizeFull();
        setSizeFull();

        splitLayout = new SplitLayout();
        splitLayout.setSizeFull();
        splitLayout.setOrientation(detailsOrientation);
        splitLayout.setSplitterPosition(100);
        splitLayout.addClassName(NO_SPLITTER);
        splitLayout.addToPrimary(selectionGrid);
        detailsPanel = new Div();
        detailsPanel.setSizeFull();
        detailsPanel.getStyle().set("display", "flex").set("flex-direction", "column").set("min-height", "0");

        if (editHandler != null) {
            ComponentRenderer<Button, T> renderer = new ComponentRenderer<>(renderEditButton(editHandler));
            selectionGrid.addColumn(renderer).setHeader("Edit").setAutoWidth(true).setFlexGrow(0).setFrozenToEnd(true);
        }

        if (detailsButtonHandler != null) {
            ComponentRenderer<Button, T> renderer = new ComponentRenderer<>(renderDetailsButton(detailsButtonHandler));
            selectionGrid.addColumn(renderer).setHeader("Details").setAutoWidth(true).setFlexGrow(0).setFrozenToEnd(true);
        }

        filter = new Filter((rsqlFilter, updateUrl) -> {
            selectionGrid.setRsqlFilter(rsqlFilter, true);
            filterApplied(rsqlFilter, updateUrl);
        }, rsql, alternativeRsql);
        gridLayout = new VerticalLayout(filter, splitLayout);
        gridLayout.setSizeFull();
        gridLayout.setPadding(false);
        gridLayout.setSpacing(false);
        if (addHandler != null || removeHandler != null) {
            controlsLayout = Utils.addRemoveControls(addHandler, removeHandler, selectionGrid, false);
        } else {
            controlsLayout = new HorizontalLayout();
            controlsLayout.setWidthFull();
            controlsLayout.addClassNames(
                    LumoUtility.Padding.Horizontal.XLARGE, LumoUtility.Padding.Vertical.SMALL, LumoUtility.BoxSizing.BORDER);
            controlsLayout.setAlignItems(FlexComponent.Alignment.BASELINE);
        }
        gridLayout.add(controlsLayout);
        add(gridLayout);
    }

    protected void applyFilter(final String rsqlFilter, final boolean updateUrl,
            final Function<Query<T, Void>, Stream<T>> fetchPage) {
        selectionGrid.applyRsqlFilter(rsqlFilter, fetchPage);
        filterApplied(rsqlFilter, updateUrl);
    }

    private void filterApplied(final String rsqlFilter, final boolean updateUrl) {
        closeDetailsPanel();
        if (updateUrl) {
            final UI ui = UI.getCurrent();
            final Location location = ui.getActiveViewLocation();
            final var parameters = location.getQueryParameters();
            ui.getPage().getHistory().replaceState(null, new Location(location.getPath(), rsqlFilter == null
                    ? parameters.excluding(QUERY_PARAM_FILTER)
                    : parameters.merging(QUERY_PARAM_FILTER, rsqlFilter)));
        }
    }

    private void closeDetailsPanel() {
        detailsPanel.removeAll();
        if (splitLayout.getSecondaryComponent() != null) {
            splitLayout.remove(detailsPanel);
        }
        splitLayout.setSplitterPosition(100);
        splitLayout.addClassName(NO_SPLITTER);
        selectionGrid.setHighlightedItem(null);
    }

    private void openDetailsPanel(final T selectedItem, final Function<T, Component> selectionHandler) {
        if (splitLayout.getSecondaryComponent() == null) {
            splitLayout.addToSecondary(detailsPanel);
        }
        detailsPanel.removeAll();
        splitLayout.removeClassName(NO_SPLITTER);
        splitLayout.setSplitterPosition(DEFAULT_OPEN_POSITION_SIZE);
        detailsPanel.add(selectionHandler.apply(selectedItem));
        // updates the highlight and re-renders the affected rows, so their details buttons
        // reflect the open/closed state (see renderDetailsButton)
        selectionGrid.setHighlightedItem(selectedItem);
    }

    private SerializableFunction<T, Button> renderDetailsButton(final Function<T, Component> selectionHandler) {
        return selectedItem -> {
            // derive the icon from the open/closed state so it stays correct across row re-renders
            final boolean open = selectionGrid.isHighlighted(selectedItem);
            final Button button = new Button((open ? VaadinIcon.CLOSE : VaadinIcon.EYE).create());
            button.getStyle().set(COLOR, open ? VAR_LUMO_PRIMARY_COLOR : VAR_LUMO_SECONDARY_TEXT_COLOR);

            button.addClickListener(event -> {
                if (selectionGrid.isHighlighted(selectedItem)) {
                    closeDetailsPanel();
                } else {
                    openDetailsPanel(selectedItem, selectionHandler);
                }
            });

            button.setTooltipText("Show details");
            button.addThemeVariants(ButtonVariant.LUMO_SMALL);
            return button;
        };
    }

    private SerializableFunction<T, Button> renderEditButton(final Function<T, CompletionStage<Void>> editHandler) {
        return item -> {
            final Button button = new Button(VaadinIcon.EDIT.create());
            button.getStyle().set(COLOR, VAR_LUMO_SECONDARY_TEXT_COLOR);
            button.addClickListener(event -> editHandler.apply(item).thenAccept(v -> selectionGrid.refreshGrid(false)));
            button.setTooltipText("Edit");
            button.addThemeVariants(ButtonVariant.LUMO_SMALL);
            return button;
        };
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        var params = event.getLocation().getQueryParameters();
        params.getSingleParameter(QUERY_PARAM_FILTER)
                .ifPresent(f -> {
                    var newPage = event.getTrigger() == NavigationTrigger.UI_NAVIGATE;
                    selectionGrid.setRsqlFilter(f, newPage);
                    filter.setFilter(f, newPage);
                });

    }
}
