/**
 * Copyright (c) 2015 Bosch Software Innovations GmbH and others
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.repository.jpa.model;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.NamedAttributeNode;
import jakarta.persistence.NamedEntityGraph;
import jakarta.persistence.NamedEntityGraphs;
import jakarta.persistence.NamedSubgraph;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.eclipse.hawkbit.repository.event.EventPublisherHolder;
import org.eclipse.hawkbit.repository.event.remote.DistributionSetDeletedEvent;
import org.eclipse.hawkbit.repository.event.remote.entity.DistributionSetCreatedEvent;
import org.eclipse.hawkbit.repository.event.remote.entity.DistributionSetUpdatedEvent;
import org.eclipse.hawkbit.repository.exception.DistributionSetTypeUndefinedException;
import org.eclipse.hawkbit.repository.exception.LockedException;
import org.eclipse.hawkbit.repository.exception.UnsupportedSoftwareModuleForThisDistributionSetException;
import org.eclipse.hawkbit.repository.model.DistributionSet;
import org.eclipse.hawkbit.repository.model.DistributionSetTag;
import org.eclipse.hawkbit.repository.model.DistributionSetType;
import org.eclipse.hawkbit.repository.model.SoftwareModule;
import org.springframework.context.ApplicationEvent;
import org.springframework.core.annotation.Order;

/**
 * Jpa implementation of {@link DistributionSet}.
 */
@NoArgsConstructor // Default constructor for JPA
@Getter
@ToString(callSuper = true)
@Entity
@Table(name = "sp_distribution_set")
@NamedEntityGraphs({
        @NamedEntityGraph(name = "DistributionSet.detail",
                attributeNodes = { @NamedAttributeNode("modules"), @NamedAttributeNode("tags"), @NamedAttributeNode("type") }),
        // modules with their types and artifacts - all needed to describe the modules to devices (e.g. DMF), loaded up front
        // to be used detached. Only artifacts is a bag (List) - modules is a Set, so no multiple bag fetch.
        @NamedEntityGraph(name = "DistributionSet.modulesWithArtifacts",
                attributeNodes = @NamedAttributeNode(value = "modules", subgraph = "modules"),
                subgraphs = @NamedSubgraph(
                        name = "modules",
                        attributeNodes = { @NamedAttributeNode("type"), @NamedAttributeNode("artifacts") }))
})
// exception squid:S2160 - BaseEntity equals/hashcode is handling correctly for sub entities
@SuppressWarnings("squid:S2160")
public class JpaDistributionSet
        extends AbstractJpaNamedVersionedEntity
        implements DistributionSet, WithMetadata<String, String>, EventAwareEntity {

    @ToString.Exclude // printed by the @ToString.Include method below - only if loaded
    @ManyToOne(fetch = FetchType.LAZY, optional = false, targetEntity = JpaDistributionSetType.class)
    @JoinColumn(name = "ds_type", nullable = false, updatable = false)
    @NotNull
    private DistributionSetType type;

    // read-only mapping of the ds_type FK, so the type id can be read without materializing the (LAZY) type entity
    // and its EAGER elements collection - see getTypeId()
    @Column(name = "ds_type", insertable = false, updatable = false)
    private Long typeId;

    @ToString.Exclude // printed by the @ToString.Include method below - only if loaded
    @ManyToMany(targetEntity = JpaSoftwareModule.class, fetch = FetchType.LAZY)
    @JoinTable(
            name = "sp_ds_sm",
            joinColumns = { @JoinColumn(name = "ds_id", nullable = false) },
            inverseJoinColumns = { @JoinColumn(name = "sm_id", nullable = false) })
    private Set<JpaSoftwareModule> modules = new HashSet<>();

    @ToString.Exclude // printed by the @ToString.Include method below - only if loaded
    @ManyToMany(targetEntity = JpaDistributionSetTag.class)
    @JoinTable(
            name = "sp_ds_tag",
            joinColumns = { @JoinColumn(name = "ds", nullable = false) },
            inverseJoinColumns = { @JoinColumn(name = "tag", nullable = false) })
    private Set<JpaDistributionSetTag> tags = new HashSet<>();

    // no cascade option on an ElementCollection, the target objects are always persisted, merged, removed with their parent
    @ToString.Exclude // printed by the @ToString.Include method below - only if loaded
    @Getter
    @ElementCollection
    @CollectionTable(
            name = "sp_ds_metadata",
            joinColumns = { @JoinColumn(name = "ds", nullable = false) })
    @MapKeyColumn(name = "meta_key", length = DistributionSet.METADATA_MAX_KEY_SIZE)
    @Column(name = "meta_value", length = DistributionSet.METADATA_MAX_VALUE_SIZE)
    private Map<String, String> metadata = new HashMap<>();

    @Setter
    @Column(name = "locked")
    private boolean locked;

    @Setter
    @Column(name = "deleted")
    private boolean deleted;

    @Column(name = "valid")
    private boolean valid;

    @Column(name = "required_migration_step")
    private boolean requiredMigrationStep;

    @Order(0)
    public void setType(final DistributionSetType type) {
        this.type = type;
    }

    @Override
    public Set<SoftwareModule> getModules() {
        return Collections.unmodifiableSet(modules);
    }

    @SuppressWarnings("java:S1144") // used via reflection copy utils
    private JpaDistributionSet setModules(final Set<JpaSoftwareModule> modules) {
        if (modules == null) {
            return this; // do not change
        }

        modules.forEach(this::addModule); // skip if already present
        this.modules.stream().filter(module -> !modules.contains(module)).toList().forEach(this::removeModule);
        return this;
    }

    @SuppressWarnings("java:S1144") // used via reflection copy utils
    private void setRequiredMigrationStep(final boolean requiredMigrationStep) {
        if (this.requiredMigrationStep != requiredMigrationStep) {
            if (isLocked()) {
                throw new LockedException(JpaDistributionSet.class, getId(), "CHANGE_REQUIRED_MIGRATION_STEP");
            }

            this.requiredMigrationStep = requiredMigrationStep;
        }
    }

    @Override
    public Long getTypeId() {
        // typeId mirrors the ds_type FK and is populated only when the entity is loaded from the DB; a freshly
        // created (not yet reloaded) instance has it null, so fall back to the in-memory type.
        if (typeId == null && type != null) {
            typeId = type.getId();
        }
        return typeId;
    }

    @Override
    public boolean isComplete() {
        return Optional.ofNullable(type).map(dsType -> {
            if (getModules().stream().anyMatch(module -> !module.isComplete())) {
                return false; // incomplete module
            }
            final Set<Long> moduleTypeIds = getModules().stream()
                    .map(module -> module.getType().getId())
                    .collect(Collectors.toSet());
            return !moduleTypeIds.isEmpty() && moduleTypeIds.containsAll(dsType.getMandatoryModuleTypeIds());
        }).orElse(true);
    }

    public void addModule(final JpaSoftwareModule softwareModule) {
        if (isLocked()) {
            throw new LockedException(JpaDistributionSet.class, getId(), "ADD_SOFTWARE_MODULE");
        }

        checkTypeCompatability(softwareModule);

        final Optional<JpaSoftwareModule> found = modules.stream()
                .filter(module -> module.getId().equals(softwareModule.getId())).findAny();
        if (found.isPresent()) {
            return;
        }

        final long already = modules.stream().filter(module -> module.getType().getKey().equals(softwareModule.getType().getKey())).count();
        if (already >= softwareModule.getType().getMaxAssignments()) {
            modules.stream().filter(module -> module.getType().getKey().equals(softwareModule.getType().getKey()))
                    .findAny().ifPresent(modules::remove);
        }

        modules.add(softwareModule);
    }

    public void removeModule(final SoftwareModule softwareModule) {
        if (isLocked()) {
            throw new LockedException(JpaDistributionSet.class, getId(), "REMOVE_SOFTWARE_MODULE");
        }

        if (modules != null) {
            modules.removeIf(m -> m.getId().equals(softwareModule.getId()));
        }
    }

    public Set<DistributionSetTag> getTags() {
        return Collections.unmodifiableSet(tags);
    }

    public void addTag(final JpaDistributionSetTag tag) {
        if (tags == null) {
            tags = new HashSet<>();
        }
        tags.add(tag);
    }

    public void removeTag(final JpaDistributionSetTag tag) {
        if (tags != null) {
            tags.remove(tag);
        }
    }

    public void invalidate() {
        this.valid = false;
    }

    @Override
    public void fireCreateEvent() {
        publishEventWithEventPublisher(new DistributionSetCreatedEvent(this));
    }

    @Override
    public void fireUpdateEvent() {
        publishEventWithEventPublisher(new DistributionSetUpdatedEvent(this));

        if (deleted) {
            publishEventWithEventPublisher(new DistributionSetDeletedEvent(getTenant(), getId(), getClass()));
        }
    }

    @Override
    public void fireDeleteEvent() {
        publishEventWithEventPublisher(new DistributionSetDeletedEvent(getTenant(), getId(), getClass()));
    }

    private static void publishEventWithEventPublisher(final ApplicationEvent event) {
        EventPublisherHolder.getInstance().getEventPublisher().publishEvent(event);
    }

    private void checkTypeCompatability(final SoftwareModule softwareModule) {
        // we cannot allow that modules are added without a type defined
        if (type == null) {
            throw new DistributionSetTypeUndefinedException();
        }

        // check if it is allowed to such a module to this DS type
        if (!type.containsModuleType(softwareModule.getType())) {
            throw new UnsupportedSoftwareModuleForThisDistributionSetException();
        }
    }

    // lazy attributes in toString - printed only if loaded
    @ToString.Include(name = "type")
    private Object typeToString() {
        return LazyToString.ifLoaded(this, "type", () -> type);
    }

    @ToString.Include(name = "modules")
    private Object modulesToString() {
        return LazyToString.ifLoaded(this, "modules", () -> modules);
    }

    @ToString.Include(name = "tags")
    private Object tagsToString() {
        return LazyToString.ifLoaded(this, "tags", () -> tags);
    }

    @ToString.Include(name = "metadata")
    private Object metadataToString() {
        return LazyToString.ifLoaded(this, "metadata", () -> metadata);
    }
}
