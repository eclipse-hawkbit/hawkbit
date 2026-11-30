/**
 * Copyright (c) 2015 Bosch Software Innovations GmbH and others
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.repository.jpa.management;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import jakarta.persistence.EntityManager;

import cz.jirutka.rsql.parser.RSQLParserException;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.hawkbit.ql.jpa.QLSupport;
import org.eclipse.hawkbit.repository.AutoAssignmentManagement;
import org.eclipse.hawkbit.repository.TargetFilterQueryManagement;
import org.eclipse.hawkbit.repository.TargetFilterQueryManagement.Update;
import org.eclipse.hawkbit.repository.TargetFilterQueryManagement.UpdateCreate;
import org.eclipse.hawkbit.repository.exception.RSQLParameterSyntaxException;
import org.eclipse.hawkbit.repository.exception.RSQLParameterUnsupportedFieldException;
import org.eclipse.hawkbit.repository.jpa.model.JpaTarget;
import org.eclipse.hawkbit.repository.jpa.model.JpaTargetFilterQuery;
import org.eclipse.hawkbit.repository.jpa.repository.TargetFilterQueryRepository;
import org.eclipse.hawkbit.repository.model.AutoAssignment;
import org.eclipse.hawkbit.repository.model.TargetFilterQuery;
import org.eclipse.hawkbit.repository.qfields.TargetFields;
import org.eclipse.hawkbit.repository.qfields.TargetFilterQueryFields;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

/**
 * JPA implementation of {@link TargetFilterQueryManagement}.
 */
@Slf4j
@Transactional(readOnly = true)
@Validated
@Service
@ConditionalOnBooleanProperty(prefix = "hawkbit.jpa", name = { "enabled", "target-filter-management" }, matchIfMissing = true)
class JpaTargetFilterQueryManagement
        extends
        AbstractJpaRepositoryManagement<JpaTargetFilterQuery, UpdateCreate, Update, TargetFilterQueryRepository, TargetFilterQueryFields>
        implements TargetFilterQueryManagement<JpaTargetFilterQuery> {

    private final AutoAssignmentManagement<? extends AutoAssignment> autoAssignmentManagement;

    protected JpaTargetFilterQueryManagement(
            final TargetFilterQueryRepository targetFilterQueryRepository, final EntityManager entityManager,
            final AutoAssignmentManagement<? extends AutoAssignment> autoAssignmentManagement) {
        super(targetFilterQueryRepository, entityManager);
        this.autoAssignmentManagement = autoAssignmentManagement;
    }

    @Override
    @Transactional
    public JpaTargetFilterQuery create(final UpdateCreate create) {
        validate(create);
        return super.create(create);
    }

    @Override
    @Transactional
    public List<JpaTargetFilterQuery> create(final Collection<UpdateCreate> creates) {
        creates.forEach(this::validate);
        return super.create(creates);
    }

    @Override
    protected JpaTargetFilterQuery jpaEntity(final Object create) {
        return super.jpaEntity(create);
    }

    @Override
    @Transactional
    public JpaTargetFilterQuery update(final Update update) {
        validate(update);
        updateAutoAssignment(update);
        return super.update(update);
    }

    @Override
    @Transactional
    public Map<Long, JpaTargetFilterQuery> update(final Collection<Update> updates) {
        updates.forEach(update -> {
            validate(update);
            updateAutoAssignment(update);
        });
        return super.update(updates);
    }

    @Override
    @Transactional
    public void delete(final long id) {
        findLinkedAutoAssignment0(id).ifPresent(autoAssignment -> deleteLinkedAutoAssignment(id, autoAssignment.getId()));
        super.delete(id);
    }

    @Override
    @Transactional
    public void delete(final Collection<Long> ids) {
        final List<Long> linkedTargetFilterQueryIds = new ArrayList<>();
        final List<Long> linkedAutoAssignmentIds = new ArrayList<>();
        ids.forEach(id -> findLinkedAutoAssignment0(id).ifPresent(autoAssignment -> {
            linkedTargetFilterQueryIds.add(id);
            linkedAutoAssignmentIds.add(autoAssignment.getId());
        }));
        if (!linkedAutoAssignmentIds.isEmpty()) {
            deleteLinkedAutoAssignments(linkedTargetFilterQueryIds, linkedAutoAssignmentIds);
        }
        super.delete(ids);
    }

    @Override
    @Transactional
    public AutoAssignment createLinkedAutoAssignment(final long id, final AutoAssignmentManagement.Create create) {
        findLinkedAutoAssignment0(id).ifPresent(autoAssignment -> deleteLinkedAutoAssignment(id, autoAssignment.getId()));
        return autoAssignmentManagement.create(create);
    }

    @Override
    @Transactional
    public void deleteLinkedAutoAssignment(final long id) {
        autoAssignmentManagement.findByName(get(id).getName())
                .ifPresent(autoAssignment -> deleteLinkedAutoAssignment(id, autoAssignment.getId()));
    }

    @Override
    public Optional<TargetFilterQuery> findByName(final String name) {
        return jpaRepository.findByName(name);
    }

    @Override
    public Optional<AutoAssignment> findLinkedAutoAssignment(final long id) {
        return findLinkedAutoAssignment0(id);
    }

    @Override
    public void verifyTargetFilterQuerySyntax(final String query) {
        try {
            QLSupport.getInstance().validate(query, TargetFields.class, JpaTarget.class);
        } catch (final RSQLParserException | RSQLParameterUnsupportedFieldException e) {
            log.debug("The RSQL query '{}}' is invalid.", query, e);
            throw new RSQLParameterSyntaxException("Cannot create a Rollout with an empty target query filter!");
        }
    }

    private Optional<AutoAssignment> findLinkedAutoAssignment0(final long id) {
        final TargetFilterQuery targetFilterQuery = get(id);
        final Optional<AutoAssignment> searchResult = autoAssignmentManagement.findByName(targetFilterQuery.getName());
        // when auto assignment is created by a target filter query with a query having leading or trailing white space chars
        // the resulting auto assignment query is trimmed by ObjectCopyUtil. So we trim the target filter query's query while comparing
        if (searchResult.isPresent() && !searchResult.get().getTargetFilterQuery().equals(targetFilterQuery.getQuery().trim())) {
            return Optional.empty(); // present but filter doesn't match
        } else {
            return searchResult;
        }
    }

    private void validate(final UpdateCreate create) {
        Optional.ofNullable(create.getQuery())
                // if present validate the RSQL query syntax
                .ifPresent(query -> QLSupport.getInstance().validate(query, TargetFields.class, JpaTarget.class));
    }

    private void updateAutoAssignment(final Update update) {
        findLinkedAutoAssignment0(update.getId()).ifPresent(autoAssignment -> {
            if (update.getQuery() != null && !update.getQuery().equals(get(update.getId()).getQuery())) {
                final AutoAssignmentManagement.Create create = AutoAssignmentManagement.Create.builder()
                        .name(update.getName() != null ? update.getName() : autoAssignment.getName())
                        .description(autoAssignment.getDescription())
                        .targetFilterQuery(update.getQuery())
                        .distributionSet(autoAssignment.getDistributionSet())
                        .actionType(autoAssignment.getActionType())
                        .confirmationRequired(autoAssignment.isConfirmationRequired())
                        .weight(autoAssignment.getWeight().orElse(null))
                        .startAt(autoAssignment.getStartAt())
                        .build();
                deleteLinkedAutoAssignment(update.getId(), autoAssignment.getId());
                autoAssignmentManagement.create(create);
            } else if (update.getName() != null && !update.getName().equals(autoAssignment.getName())) {
                autoAssignmentManagement.update(AutoAssignmentManagement.Update.builder()
                        .id(autoAssignment.getId())
                        .name(update.getName())
                        .build());
            }
        });
    }

    private void deleteLinkedAutoAssignment(final long targetFilterQueryId, final long autoAssignmentId) {
        deleteLinkedAutoAssignments(List.of(targetFilterQueryId), List.of(autoAssignmentId));
    }

    /**
     * Deletes the auto assignments linked to target filter queries.
     *
     * <p>An auto assignment is an independent entity linked to the filter only by matching name and query (read-only
     * mapping of the target filter query). A managed target filter query keeps a reference to its auto assignment, which
     * Hibernate rejects on flush once the auto assignment is removed. The reference must not be modified: clearing it
     * makes the target filter query dirty (version increment and update event, with both EclipseLink and Hibernate).
     * Detaching would leave callers with a detached target filter query. So, the target filter queries are refreshed after
     * the removal - they stay managed and their reference is re-resolved without the removed auto assignment:
     * <ul>
     *     <li>the persistence context is flushed first - refresh discards not yet written changes of the target filter
     *     queries otherwise</li>
     *     <li>the removal is flushed - so a following create of an auto assignment with the same name (replace) isn't
     *     inserted before the delete (unique name)</li>
     * </ul>
     * Both flushes are done once for all passed ids.
     */
    private void deleteLinkedAutoAssignments(final Collection<Long> targetFilterQueryIds, final Collection<Long> autoAssignmentIds) {
        entityManager.flush();
        // served from the persistence context - the target filter queries are already loaded by the callers
        final List<JpaTargetFilterQuery> targetFilterQueries = targetFilterQueryIds.stream()
                .map(id -> entityManager.find(JpaTargetFilterQuery.class, id))
                .filter(Objects::nonNull)
                .toList();
        autoAssignmentManagement.delete(autoAssignmentIds);
        targetFilterQueries.forEach(entityManager::refresh);
        entityManager.flush();
    }
}
