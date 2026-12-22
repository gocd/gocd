/*
 * Copyright Thoughtworks, Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.thoughtworks.go.server.service;

import com.thoughtworks.go.config.*;
import com.thoughtworks.go.config.policy.SupportedAction;
import com.thoughtworks.go.config.policy.SupportedEntity;
import com.thoughtworks.go.server.domain.Username;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

import static com.thoughtworks.go.config.CaseInsensitiveString.cis;

@Service
public class SecurityService {
    private final GoConfigService goConfigService;

    @Autowired
    public SecurityService(GoConfigService goConfigService) {
        this.goConfigService = goConfigService;
    }

    public boolean hasViewPermissionForPipeline(Username username, String pipelineName) {
        return Denial.isNotForbidden(deniedViewForPipeline(username, pipelineName));
    }

    /**
     * The view authorization decision for a specific, named pipeline, as a {@link Denial} to act on (empty = allowed).
     * Computed from a single config snapshot, so a caller can distinguish 403 ({@link Denial#FORBIDDEN}) from
     * 404 ({@link Denial#NOT_FOUND}) without a second, potentially inconsistent, existence check. See
     * {@link #hasViewPermissionForPipeline} for the break-glass rationale.
     */
    public @NotNull Optional<Denial> deniedViewForPipeline(Username username, String pipelineName) {
        UserPermissions permissions = permissionsFor(username);
        return permissions.decide(permissions.groupOfPipeline(pipelineName), permissions::hasViewPermission);
    }

    /**
     * Strict view authorization for <em>filtering collections</em> of pipelines. A pipeline that is not present in the
     * current config (deleted/renamed/unknown) is treated as not viewable for <em>everyone</em> (except that, as
     * everywhere, disabling security makes all pipelines viewable), so deleted pipelines never surface in listings —
     * not even to super-admins. Contrast with {@link #hasViewPermissionForPipeline}, which grants super-admin
     * break-glass for missing pipelines.
     */
    public boolean hasViewPermissionForConfiguredPipeline(Username username, String pipelineName) {
        UserPermissions permissions = permissionsFor(username);
        return permissions.groupOfPipeline(pipelineName)
            .map(permissions::hasViewPermission)
            .orElseGet(() -> !permissions.config().isSecurityEnabled());
    }

    public boolean hasViewPermissionForGroup(Username username, String pipelineGroupName) {
        UserPermissions permissions = permissionsFor(username);
        return permissions.group(pipelineGroupName)
            .map(permissions::hasViewPermission)
            .orElseGet(permissions::hasAdminPermission);
    }

    /**
     * The admin authorization decision for a pipeline group, as a {@link Denial} to act on (empty = allowed).
     * Consistent with {@link #deniedAdminForPipeline}: an <em>existing</em> group the user cannot administer is
     * FORBIDDEN, while a group absent from the current config is NOT_FOUND for those entitled to know it is gone
     * (super-admins, or when security is disabled) and FORBIDDEN otherwise.
     */
    public @NotNull Optional<Denial> deniedAdminForGroup(Username username, String groupName) {
        UserPermissions permissions = permissionsFor(username);
        return permissions.decide(permissions.group(groupName), permissions::hasAdminPermission);
    }

    /**
     * Capability: may this user administer (create/edit/delete pipelines in) the given group? Security-aware — true
     * when security is disabled or the user is a super-admin, otherwise true only if they are an admin of the
     * (existing) group. Equivalent to "{@link #deniedAdminForGroup} is not FORBIDDEN"; a group that does not exist is
     * not administrable outside the security-off / super-admin short-circuits.
     */
    public boolean hasAdminPermissionForGroup(Username username, String groupName) {
        return Denial.isNotForbidden(deniedAdminForGroup(username, groupName));
    }

    /**
     * Operate authorization gate for a specific, named pipeline that may no longer exist in the current config.
     * Missing pipeline → break-glass only (super-admin, or security disabled); everyone else is denied.
     * See {@link #hasViewPermissionForPipeline} for the rationale; use {@link #deniedOperateForPipeline} when you
     * need to distinguish 403 from 404.
     */
    public boolean hasOperatePermissionForPipeline(Username username, String pipelineName) {
        return Denial.isNotForbidden(deniedOperateForPipeline(username, pipelineName));
    }

    /**
     * The operate authorization decision for a specific, named pipeline, as a {@link Denial} to act on (empty = allowed).
     * See {@link #deniedViewForPipeline}.
     */
    public @NotNull Optional<Denial> deniedOperateForPipeline(Username username, String pipelineName) {
        UserPermissions permissions = permissionsFor(username);
        return permissions.decide(permissions.groupOfPipeline(pipelineName), permissions::hasOperatePermission);
    }

    /**
     * Admin authorization gate for a specific, named pipeline that may no longer exist in the current config.
     * Missing pipeline → break-glass only (super-admin, or security disabled); everyone else is denied.
     * See {@link #hasViewPermissionForPipeline} for the rationale; use {@link #deniedAdminForPipeline} when you
     * need to distinguish 403 from 404.
     */
    public boolean hasAdminPermissionForPipeline(Username username, String pipelineName) {
        return Denial.isNotForbidden(deniedAdminForPipeline(username, pipelineName));
    }

    /**
     * The admin authorization decision for a specific, named pipeline, as a {@link Denial} to act on (empty = allowed).
     * See {@link #deniedViewForPipeline}.
     */
    public @NotNull Optional<Denial> deniedAdminForPipeline(Username username, String pipelineName) {
        UserPermissions permissions = permissionsFor(username);
        return permissions.decide(permissions.groupOfPipeline(pipelineName), permissions::hasAdminPermission);
    }

    public boolean hasOperatePermissionForGroup(Username username, String groupName) {
        UserPermissions permissions = permissionsFor(username);
        return permissions.group(groupName)
            .map(permissions::hasOperatePermission)
            .orElseGet(permissions::hasAdminPermission);
    }

    /**
     * Capability: may this user operate (e.g. rerun) the given stage? Unlike pipelines and groups there is no
     * break-glass here: no-one can operate a stage that is not in config.
     */
    public boolean hasOperatePermissionForStage(Username username, String pipelineName, String stageName) {
        return deniedOperateForStage(username, pipelineName, stageName).isEmpty();
    }

    /**
     * The operate authorization decision for a stage, as a {@link Denial} to act on (empty = allowed). A stage absent
     * from the current config is NOT_FOUND for those entitled to know it is gone (super-admins, or anyone when security
     * is disabled) and FORBIDDEN otherwise; callers decide whether NOT_FOUND permits anything (e.g. cancelling it).
     */
    public @NotNull Optional<Denial> deniedOperateForStage(Username username, String pipelineName, String stageName) {
        UserPermissions permissions = permissionsFor(username);
        PipelineConfigs group = permissions.groupOfPipeline(pipelineName).orElse(null);
        Optional<StageConfig> stage = Optional.ofNullable(group)
            .map(g -> g.findBy(cis(pipelineName)))
            .map(pipeline -> pipeline.findBy(cis(stageName)));
        return permissions.decide(stage, s -> permissions.hasOperatePermission(group, s));
    }

    private UserPermissions permissionsFor(Username username) {
        return new UserPermissions(goConfigService.getCurrentConfig(), username);
    }

    /**
     * Authorization decisions for one user against a single config snapshot, so each check resolves the resource once
     * and is neither repeated nor split across config versions if the config is reloaded mid-check.
     */
    private record UserPermissions(CruiseConfig config, Username username) {
        Optional<PipelineConfigs> group(String groupName) {
            return config.getGroups().findGroupOptional(groupName);
        }

        Optional<PipelineConfigs> groupOfPipeline(String pipelineName) {
            return config.getGroups().findGroupByPipelineOptional(cis(pipelineName));
        }

        // How the gate/denied* checks treat a resource absent from the current config (deleted/renamed, or not yet
        // materialised from a config repo at startup): those entitled to know it is genuinely gone (super-admins, or
        // anyone when security is disabled) get NOT_FOUND; everyone else gets FORBIDDEN so we do not reveal its existence.
        <T> @NotNull Optional<Denial> decide(Optional<T> resource, Predicate<T> permission) {
            return resource
                .map(r -> Denial.unless(permission.test(r)))
                .orElseGet(() -> Optional.of(hasAdminPermission() ? Denial.NOT_FOUND : Denial.FORBIDDEN));
        }

        boolean hasViewPermission(PipelineConfigs group) {
            return hasAdminPermission(group) || group.hasViewPermission(username.getUsername(), config.server().security()::isUserMemberOfRole);
        }

        boolean hasOperatePermission(PipelineConfigs group) {
            return hasAdminPermission(group) || group.hasOperatePermission(username.getUsername(), config.server().security()::isUserMemberOfRole);
        }

        boolean hasOperatePermission(PipelineConfigs group, StageConfig stage) {
            if (!config.isSecurityEnabled()) {
                return true;
            }
            return stage.hasOperatePermissionDefined()
                ? hasAdminPermission(group) || isConfiguredAsStageOperator(stage)
                : hasOperatePermission(group);
        }

        boolean hasAdminPermission(PipelineConfigs group) {
            return hasAdminPermission() || isConfiguredAsGroupAdmin(group);
        }

        // Super-admin, or anyone when security is disabled (see SecurityConfig#isAdmin)
        boolean hasAdminPermission() {
            return config.isAdministrator(CaseInsensitiveString.str(username.getUsername()));
        }

        // Literal config check, applying no security-disabled or super-admin short-circuits
        boolean isConfiguredAsGroupAdmin(PipelineConfigs group) {
            return group.hasAdminPermission(username.getUsername(), config.server().security().getRoles().memberRoles(new AdminUser(username.getUsername())));
        }

        // Listed, directly or via a role, in the stage's own operate permissions
        boolean isConfiguredAsStageOperator(StageConfig stage) {
            RolesConfig roles = config.server().security().getRoles();
            return stage.getApproval().getAuthConfig().stream().anyMatch(operator -> {
                if (operator instanceof AdminRole) {
                    Role role = roles.findByName(operator.getName());
                    return role != null && role.getUsers().stream().anyMatch(roleUser -> roleUser.getName().equals(username.getUsername()));
                }
                return operator.getName().equals(username.getUsername());
            });
        }
    }

    public boolean hasAdminPermission(Username username) {
        return !isSecurityEnabled() || goConfigService.hasAdminPermission(username);
    }

    public boolean isSecurityEnabled() {
        return goConfigService.isSecurityEnabled();
    }

    public boolean canViewSomeAdminPage(Username username) {
        return canEditSomeAdminPage(username) || hasViewPermissionForSomeTemplate(username);
    }

    public boolean canEditSomeAdminPage(Username username) {
        return hasAdminPermission(username) || isConfiguredAsAdminOfSomeGroup(username) || hasAdminPermissionForSomeTemplate(username);
    }

    public boolean canCreatePipelines(Username username) {
        return hasAdminPermission(username) || isConfiguredAsAdminOfSomeGroup(username);
    }

    public boolean hasViewOrOperatePermissionForPipeline(Username username, String pipelineName) {
        return hasViewPermissionForPipeline(username, pipelineName) || hasOperatePermissionForPipeline(username, pipelineName);
    }

    public boolean isConfiguredAsAdminOfSomeGroup(Username username) {
        return goConfigService.isConfiguredAsAdminOfSomeGroup(username);
    }

    public List<String> modifiableGroupsForUser(Username userName) {
        if (hasAdminPermission(userName)) {
            return goConfigService.allGroupNames();
        }
        List<String> modifiableGroups = new ArrayList<>();
        for (String group : goConfigService.allGroupNames()) {
            if (hasAdminPermissionForGroup(userName, group)) {
                modifiableGroups.add(group);
            }
        }
        return modifiableGroups;
    }

    public boolean hasAdminPermissionForSomeTemplate(Username username) {
        return goConfigService.cruiseConfig().isAuthorizedToEditTemplates(username.getUsername());
    }

    // A template missing from config is only accessible via break-glass (super-admin, or security disabled), as with
    // pipelines and groups, so we do not reveal to others whether it exists.
    public boolean hasAdminPermissionForTemplate(Username username, CaseInsensitiveString templateName) {
        CruiseConfig config = goConfigService.cruiseConfig();
        return Optional.ofNullable(config.findTemplate(templateName))
            .map(template -> config.isAuthorizedToEditTemplate(username.getUsername(), template))
            .orElseGet(() -> new UserPermissions(config, username).hasAdminPermission());
    }

    public boolean hasViewPermissionForTemplate(Username username, CaseInsensitiveString templateName) {
        CruiseConfig config = goConfigService.cruiseConfig();
        return Optional.ofNullable(config.findTemplate(templateName))
            .map(template -> config.isAuthorizedToViewTemplate(username.getUsername(), template))
            .orElseGet(() -> new UserPermissions(config, username).hasAdminPermission());
    }

    public boolean hasViewPermissionForSomeTemplate(Username username) {
        return goConfigService.cruiseConfig().isAuthorizedToViewTemplates(username.getUsername());
    }

    public boolean hasPolicyPermission(Username username, SupportedAction action, SupportedEntity entity, String resource, String resourceToOperateWithin) {
        if (hasAdminPermission(username)) {
            return true;
        }

        List<Role> roles = goConfigService.rolesForUser(username.getUsername());

        boolean hasPermission = false;
        for (Role role : roles) {
            if (role.hasExplicitDenyPermissionsFor(action, entity.getEntityType(), resource, resourceToOperateWithin)) {
                return false;
            }

            if (role.hasPermissionsFor(action, entity.getEntityType(), resource, resourceToOperateWithin)) {
                hasPermission = true;
            }
        }

        return hasPermission;
    }

    /**
     * Why an authorization decision refused access, so a caller can respond consistently without a second config lookup.
     * Deliberately transport-agnostic: {@link SecurityService} decides <em>which</em> denial applies, and each web layer
     * maps it to its own mechanism (e.g. FORBIDDEN → HTTP 403, NOT_FOUND → HTTP 404).
     *
     * @see SecurityService#deniedViewForPipeline
     */
    public enum Denial {
        /**
         * The caller may not see or act on the resource, or we cannot answer whether they may (so we must not reveal
         * that it exists).
         */
        FORBIDDEN,

        /**
         * The resource is absent from the current config and the caller is entitled to be told so — a super-admin, or
         * any user when security is disabled.
         */
        NOT_FOUND;

        private static @NotNull Optional<Denial> unless(boolean allowed) {
            return allowed ? Optional.empty() : Optional.of(FORBIDDEN);
        }

        private static boolean isNotForbidden(Optional<Denial> denial) {
            return denial.map(d -> d != FORBIDDEN).orElse(true);
        }
    }
}
