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

import jakarta.persistence.Access;
import jakarta.persistence.AccessType;
import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PostRemove;
import jakarta.persistence.PostUpdate;
import jakarta.persistence.Version;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.eclipse.hawkbit.auth.SpRole;
import org.eclipse.hawkbit.repository.jpa.executor.AfterTransactionCommitExecutor;
import org.eclipse.hawkbit.repository.model.BaseEntity;
import org.hibernate.Hibernate;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Base hawkBit entity class containing the common attributes for Hibernate.
 */
@NoArgsConstructor(access = AccessLevel.PROTECTED) // Default constructor needed for JPA entities.
@MappedSuperclass
@EntityListeners({ AuditingEntityListener.class, EntityInterceptorListener.class })
// exception squid:S2160 - BaseEntity equals/hashcode is handling correctly for sub entities
@SuppressWarnings("squid:S2160")
public abstract class AbstractJpaBaseEntity implements BaseEntity {

    protected static final int USERNAME_FIELD_LENGTH = 64;

    @Setter // should be used just for test purposes
    @Getter
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Setter // should be used just for test purposes
    @Getter
    @Version
    @Column(name = "optlock_revision")
    private int optLockRevision = 1;

    // Audit fields. use property access to ensure that setters will be called and checked for modification
    // (touch implementation depends on setLastModifiedAt(1).
    private String createdBy;
    private long createdAt;
    private String lastModifiedBy;
    private long lastModifiedAt;

    @CreatedBy
    public void setCreatedBy(final String createdBy) {
        this.createdBy = createdBy;
    }

    @Column(name = "created_by", updatable = false, nullable = false, length = USERNAME_FIELD_LENGTH)
    @Access(AccessType.PROPERTY)
    public String getCreatedBy() {
        return createdBy;
    }

    @CreatedDate
    public void setCreatedAt(final long createdAt) {
        this.createdAt = createdAt;
    }

    @Column(name = "created_at", updatable = false, nullable = false)
    @Access(AccessType.PROPERTY)
    public long getCreatedAt() {
        return createdAt;
    }

    @LastModifiedBy
    public void setLastModifiedBy(final String lastModifiedBy) {
        if (this.lastModifiedBy != null && SpRole.isController()) {
            // initialized and controller = doesn't update
            return;
        }

        this.lastModifiedBy = lastModifiedBy;
    }

    @Column(name = "last_modified_by", nullable = false, length = USERNAME_FIELD_LENGTH)
    @Access(AccessType.PROPERTY)
    public String getLastModifiedBy() {
        return lastModifiedBy == null ? createdBy : lastModifiedBy;
    }

    @LastModifiedDate
    public void setLastModifiedAt(final long lastModifiedAt) {
        if (this.lastModifiedAt != 0 && SpRole.isController()) {
            // initialized and controller = doesn't update
            return;
        }

        this.lastModifiedAt = lastModifiedAt;
    }

    @Column(name = "last_modified_at", nullable = false)
    @Access(AccessType.PROPERTY)
    public long getLastModifiedAt() {
        return lastModifiedAt == 0 ? createdAt : lastModifiedAt;
    }

    /**
     * Defined equals/hashcode strategy for the repository in general is that an entity is equal if it has the same {@link #getId()} and
     * {@link #getOptLockRevision()} and class.
     */
    @Override
    // Exception squid:S864 - generated code
    @SuppressWarnings({ "squid:S864" })
    public int hashCode() {
        final int prime = 31;
        int result = 1;
        result = prime * result + (getId() == null ? 0 : getId().hashCode());
        result = prime * result + getOptLockRevision();
        result = prime * result + getClass().getName().hashCode();
        return result;
    }

    /**
     * Defined equals/hashcode strategy for the repository in general is that an entity is equal if it has the same {@link #getId()} and
     * {@link #getOptLockRevision()} and class.
     */
    @Override
    public boolean equals(final Object obj) {
        if (this == obj) {
            return true;
        }
        if (obj == null) {
            return false;
        }
        if (!getClass().isInstance(obj)) {
            return false;
        }
        final BaseEntity other = (BaseEntity) obj;
        final Long thisId = getId();
        final Long otherId = other.getId();
        if (thisId == null) {
            if (otherId != null) {
                return false;
            }
        } else if (!thisId.equals(otherId)) {
            return false;
        }
        return getOptLockRevision() == other.getOptLockRevision();
    }

    @Override
    public String toString() {
        // The entities are bytecode enhanced and have no subclass entities, so Hibernate represents not initialized references
        // as enhanced proxies - instances of the entity class itself with only the id set (not HibernateProxy). For them
        // toString runs on the not initialized instance and reading any non-id state would load it (or throw
        // LazyInitializationException out of session), so the check is needed. A HibernateProxy (would be used only for
        // entity hierarchies) initializes the target before delegating any non-id method, toString included.
        return getClass().getSimpleName() + " [id=" + getId() +
                (Hibernate.isInitialized(this) ? " / optLockRevision=" + getOptLockRevision() : " / not initialized") + "]";
    }

    @PostPersist
    public void postInsert() {
        if (this instanceof EventAwareEntity eventAwareEntity) {
            doNotify(eventAwareEntity::fireCreateEvent);
        }
    }

    @PostUpdate
    public void postUpdate() {
        if (this instanceof EventAwareEntity eventAwareEntity) {
            doNotify(eventAwareEntity::fireUpdateEvent);
        }
    }

    @PostRemove
    public void postDelete() {
        if (this instanceof EventAwareEntity eventAwareEntity) {
            doNotify(eventAwareEntity::fireDeleteEvent);
        }
    }

    protected static void doNotify(final Runnable runnable) {
        // fire events onl AFTER transaction commit
        AfterTransactionCommitExecutor.afterCommit(runnable);
    }
}
