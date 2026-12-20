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
package com.thoughtworks.go.config;

import com.thoughtworks.go.config.preprocessor.SkipParameterResolution;
import com.thoughtworks.go.domain.ConfigErrors;
import com.thoughtworks.go.domain.config.Admin;
import lombok.*;
import lombok.experimental.Accessors;
import org.jetbrains.annotations.TestOnly;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.thoughtworks.go.config.CaseInsensitiveString.cis;
import static org.apache.commons.lang3.StringUtils.isBlank;

@Getter
@Setter
@EqualsAndHashCode
@Accessors(chain = true)
@NoArgsConstructor(access = AccessLevel.PUBLIC)
@AllArgsConstructor(access = AccessLevel.NONE)
@ConfigTag(value = "approval")
//TODO: ChrisS: Make this a proper enumeration
public class Approval implements Validatable, ParamsAttributeAware {
    public static final String TYPE = "type";
    public static final String ALLOW_ONLY_ON_SUCCESS = "allow_only_on_success";

    public static final String TYPE_SUCCESS = "success";
    public static final String TYPE_MANUAL = "manual";

    @ConfigSubtag(optional = true)
    private AuthConfig authConfig = new AuthConfig();

    @ConfigAttribute(value = "type", optional = false, alwaysWrite = true)
    @SkipParameterResolution
    private String type = TYPE_MANUAL;

    @ConfigAttribute(value = "allowOnlyOnSuccess")
    @SkipParameterResolution
    private boolean allowOnlyOnSuccess = false;

    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @EqualsAndHashCode.Exclude
    private ConfigErrors errors = new ConfigErrors();

    public static Approval automaticApproval() {
        return new Approval().setType(TYPE_SUCCESS);
    }

    public static Approval manualApproval() {
        return new Approval().setType(TYPE_MANUAL);
    }

    @TestOnly
    public Approval(AuthConfig authConfig) {
        setType(TYPE_MANUAL).setAuthConfig(authConfig);
    }

    public boolean isManual() {
        return TYPE_MANUAL.equals(type);
    }

    public boolean isAuthorizationDefined() {
        return !this.authConfig.isEmpty();
    }

    public boolean validateTree(ValidationContext validationContext) {
        validate(validationContext);
        boolean isValid = errors.isEmpty();
        isValid = validateAuthConfig(validationContext, isValid);
        return isValid;
    }

    private boolean validateAuthConfig(ValidationContext validationContext, boolean isValid) {
        for (Admin admin : authConfig) {
            admin.validate(validationContext);
            authConfig.errors().addAll(admin.errors());
            isValid = admin.errors().isEmpty() && isValid;
        }
        return isValid;
    }

    @Override
    public void validate(ValidationContext validationContext) {
        if (!isValidTypeValue()) {
            errors.add(TYPE, String.format("You have defined approval type as '%s'. Approval can only be of the type '%s' or '%s'.", type, TYPE_MANUAL, TYPE_SUCCESS));
        }
        validateOperatePermissions(validationContext);
    }

    private void validateOperatePermissions(ValidationContext validationContext) {
        if (validationContext.isWithinPipelines()) {
            PipelineConfigs group = validationContext.getPipelineGroup();
            if (!group.hasOperationPermissionDefined()) {
                return;
            }

            AdminsConfig groupOperators = group.getAuthorization().getOperationConfig();
            SecurityConfig serverSecurityConfig = validationContext.getServerSecurityConfig();
            RolesConfig roles = serverSecurityConfig.getRoles();

            for (Admin approver : authConfig) {
                boolean approverIsASuperAdmin = serverSecurityConfig.isAdmin(approver);
                boolean approverIsAGroupAdmin = group.hasAdminPermission(approver.getName(), roles.memberRoles(approver));

                boolean approverIsNotAnAdmin = !(approverIsASuperAdmin || approverIsAGroupAdmin);
                boolean approverIsNotAGroupOperator = !groupOperators.has(approver, roles.memberRoles(approver));

                if (approverIsNotAnAdmin && approverIsNotAGroupOperator) {
                    approver.addError(String.format("%s \"%s\" who is not authorized to operate pipeline group `%s` can not be authorized to approve stage", approver.describe(), approver, group.getGroup()));
                }
            }
        }
    }

    private boolean isValidTypeValue() {
        return type.equals(TYPE_MANUAL) || type.equals(TYPE_SUCCESS);
    }

    @SuppressWarnings("unchecked")
    @Override
    public void setConfigAttributes(Object attributes) {
        Map<String, String> attributeMap = (Map<String, String>) attributes;
        if (attributeMap.containsKey(TYPE)) {
            type = attributeMap.get(TYPE);
        }

        if (attributeMap.containsKey("allowOnlyOnSuccess")) {
            this.allowOnlyOnSuccess = attributeMap.get("allowOnlyOnSuccess").equals("true");
        }
    }

    @Override
    public ConfigErrors errors() {
        return errors;
    }

    public List<ConfigErrors> getAllErrors() {
        return ErrorCollector.getAllErrors(this);
    }

    @Override
    public void addError(String fieldName, String message) {
        errors.add(fieldName, message);
    }

    public void addAdmin(Admin... admins) {
        for (Admin admin : admins) {
            if (!authConfig.contains(admin)) {
                authConfig.add(admin);
            }
        }
    }

    public String getDisplayName() {
        return type.equals(TYPE_MANUAL) ? "Manual" : "On Success";
    }

    public void setOperatePermissions(List<Map<String, String>> usersMap, List<Map<String, String>> rolesMap) {
        authConfig.clear();

        if (usersMap != null) {
            addAdmin(extractAdminUsers(usersMap));
        }
        if (rolesMap != null) {
            addAdmin(extractAdminRole(rolesMap));
        }
    }

    private Admin[] extractAdminUsers(List<Map<String, String>> map) {
        List<Admin> result = new ArrayList<>(map.size());
        for (Map<String, String> usernameMap : map) {
            String value = usernameMap.get("name").trim();
            if (!isBlank(value)) {
                result.add(new AdminUser(cis(value)));
            }
        }
        return result.toArray(new Admin[0]);
    }

    private Admin[] extractAdminRole(List<Map<String, String>> map) {
        List<Admin> result = new ArrayList<>(map.size());
        for (Map<String, String> usernameMap : map) {
            String value = usernameMap.get("name").trim();
            if (!isBlank(value)) {
                result.add(new AdminRole(cis(value)));
            }
        }
        return result.toArray(new Admin[0]);
    }

    public void removeOperatePermissions() {
        authConfig.clear();
    }
}
