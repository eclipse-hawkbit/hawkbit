/**
 * Copyright (c) 2026 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.hawkbit.mcp.server.config;

import java.time.Duration;
import java.util.Locale;

import jakarta.validation.constraints.NotBlank;

import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configuration properties for the standalone hawkBit MCP server.
 */
@Data
@Validated
@ConfigurationProperties(prefix = "hawkbit.mcp")
public class HawkbitMcpProperties {

    public static final String OP_LIST = "list";
    public static final String OP_CREATE = "create";
    public static final String OP_UPDATE = "update";
    public static final String OP_DELETE = "delete";
    public static final String OP_DELETE_BATCH = "delete-batch";

    /**
     * Base URL of the hawkBit Management API (e.g., <a href="http://localhost:8080">...</a>).
     */
    @NotBlank(message = "hawkbit.mcp.mgmt-url must be configured")
    private String mgmtUrl;

    /**
     * Username for hawkBit authentication (used in STDIO mode).
     * Read directly from HAWKBIT_USERNAME environment variable.
     */
    @Value("${HAWKBIT_USERNAME:#{null}}")
    private String username;

    /**
     * Password for hawkBit authentication (used in STDIO mode).
     * Read directly from HAWKBIT_PASSWORD environment variable.
     */
    @Value("${HAWKBIT_PASSWORD:#{null}}")
    private String password;

    /**
     * Check if static credentials are configured.
     * Allows empty strings as valid values (for users who intentionally set empty password).
     */
    public boolean hasStaticCredentials() {
        return username != null && password != null;
    }

    /**
     * Whether to enable the built-in hawkBit tools.
     * Set to <code>false</code> to provide custom tool implementations.
     */
    private boolean toolsEnabled = true;

    /**
     * Whether to enable the built-in hawkBit documentation resources.
     * Set <code>false</code> provide custom resource implementations.
     */
    private boolean resourcesEnabled = true;

    /**
     * Whether to enable the built-in hawkBit prompts.
     * Set <code>false</code> provide custom prompt implementations.
     */
    private boolean promptsEnabled = true;

    /**
     * Authentication validation configuration.
     */
    private Validation validation = new Validation();

    /**
     * Operations configuration for enabling/disabling specific operations.
     */
    private Operations operations = new Operations();

    /**
     * Configuration for pre-authentication validation against hawkBit.
     */
    @Data
    public static class Validation {

        /**
         * Whether to validate authentication against hawkBit before processing MCP requests.
         */
        private boolean enabled = true;

        /**
         * Duration to cache authentication validation results.
         * Shorter values are more secure but increase load on hawkBit.
         */
        private Duration cacheTtl = Duration.ofSeconds(60);

        /**
         * Maximum number of entries in the authentication validation cache.
         */
        private int cacheMaxSize = 1000;
    }

    /**
     * Configuration for enabling/disabling operations at global and per-entity levels.
     */
    @Data
    public static class Operations {

        // Global defaults
        private boolean listEnabled = true;
        private boolean createEnabled = true;
        private boolean updateEnabled = true;
        private boolean deleteEnabled = true;

        // Per-entity overrides (null = use global)
        private EntityConfig targets = new EntityConfig();
        private RolloutConfig rollouts = new RolloutConfig();
        private EntityConfig distributionSets = new EntityConfig();
        private ActionConfig actions = new ActionConfig();
        private EntityConfig softwareModules = new EntityConfig();
        private EntityConfig targetFilters = new EntityConfig();

        /**
         * Check if an operation is enabled for an entity: the per-entity setting, if set, overrides the global one.
         *
         * @param operation operation name, case-insensitive, '_' and '-' are equivalent (e.g. {@code DELETE_BATCH})
         * @param entity per-entity configuration, may be {@code null} (then only the global setting applies)
         * @return {@code true} if the operation is enabled
         */
        public boolean isOperationEnabled(final String operation, final OperationToggles entity) {
            final Boolean entitySetting = entity == null ? null : entity.getOperationEnabled(operation);
            return entitySetting != null ? entitySetting : isGlobalOperationEnabled(operation);
        }

        /**
         * Check if an operation is enabled globally. Batch delete is a delete, so it is governed by the global
         * {@code delete-enabled}.
         */
        public boolean isGlobalOperationEnabled(final String operation) {
            return switch (normalize(operation)) {
                case OP_LIST -> listEnabled;
                case OP_CREATE -> createEnabled;
                case OP_UPDATE -> updateEnabled;
                case OP_DELETE, OP_DELETE_BATCH -> deleteEnabled;
                default -> true;
            };
        }
    }

    /**
     * Per-entity operation switches.
     */
    public interface OperationToggles {

        /**
         * Get the enabled state for an operation, or {@code null} if not set (use global).
         *
         * @param operation operation name, case-insensitive, '_' and '-' are equivalent
         */
        Boolean getOperationEnabled(String operation);
    }

    /**
     * Per-entity operation configuration.
     */
    @Data
    public static class EntityConfig implements OperationToggles {

        private Boolean listEnabled;
        private Boolean createEnabled;
        private Boolean updateEnabled;
        private Boolean deleteEnabled;

        @Override
        public Boolean getOperationEnabled(final String operation) {
            return switch (normalize(operation)) {
                case OP_LIST -> listEnabled;
                case OP_CREATE -> createEnabled;
                case OP_UPDATE -> updateEnabled;
                case OP_DELETE -> deleteEnabled;
                default -> null;
            };
        }
    }

    /**
     * Rollout-specific operation configuration including lifecycle operations.
     */
    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class RolloutConfig extends EntityConfig {

        private Boolean startEnabled = true;
        private Boolean pauseEnabled = true;
        private Boolean stopEnabled = true;
        private Boolean resumeEnabled = true;
        private Boolean approveEnabled = true;
        private Boolean denyEnabled = true;
        private Boolean retryEnabled = true;
        private Boolean triggerNextGroupEnabled = true;

        @Override
        public Boolean getOperationEnabled(final String operation) {
            final Boolean baseResult = super.getOperationEnabled(operation);
            if (baseResult != null) {
                return baseResult;
            }
            return switch (normalize(operation)) {
                case "start" -> startEnabled;
                case "pause" -> pauseEnabled;
                case "stop" -> stopEnabled;
                case "resume" -> resumeEnabled;
                case "approve" -> approveEnabled;
                case "deny" -> denyEnabled;
                case "retry" -> retryEnabled;
                case "trigger-next-group" -> triggerNextGroupEnabled;
                default -> null;
            };
        }
    }

    /**
     * Action-specific operation configuration. {@code deleteBatchEnabled} not set means fall back to
     * {@code deleteEnabled}, and then to the global {@code delete-enabled}.
     */
    @Data
    public static class ActionConfig implements OperationToggles {

        private Boolean listEnabled;
        private Boolean deleteEnabled;
        private Boolean deleteBatchEnabled;

        @Override
        public Boolean getOperationEnabled(final String operation) {
            return switch (normalize(operation)) {
                case OP_LIST -> listEnabled;
                case OP_DELETE -> deleteEnabled;
                case OP_DELETE_BATCH -> deleteBatchEnabled != null ? deleteBatchEnabled : deleteEnabled;
                default -> null;
            };
        }
    }

    private static String normalize(final String operation) {
        return operation.toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
