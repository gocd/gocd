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
import com.thoughtworks.go.helper.ConfigFileFixture;
import com.thoughtworks.go.server.dao.DatabaseAccessHelper;
import com.thoughtworks.go.server.domain.Username;
import com.thoughtworks.go.util.GoConfigFileHelper;
import com.thoughtworks.go.util.SystemEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import java.util.List;

import static com.thoughtworks.go.config.CaseInsensitiveString.cis;
import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = {
    "classpath:/applicationContext-global.xml",
    "classpath:/applicationContext-dataLocalAccess.xml",
    "classpath:/testPropertyConfigurer.xml",
    "classpath:/spring-all-servlet.xml",
})
public class SecurityServiceIntegrationTest {
    private static final String GROUP_NAME = "group";
    private static final String PIPELINE_NAME = "cruise";
    private static final String STAGE_NAME = "dev";
    private static final String JOB_NAME = "job";
    private static final String ADMIN = "admin1";
    private static final String PIPELINE_ADMIN = "pipelineAdmin";
    private static final String VIEWER = "viewer";
    private static final String OPERATOR = "operator";
    private static final String HACKER = "hacker";

    @Autowired private GoConfigDao goConfigDao;
    @Autowired private SecurityService securityService;
    @Autowired private SystemEnvironment systemEnvironment;
    @Autowired private DatabaseAccessHelper dbHelper;
    private GoConfigFileHelper configHelper;

    @BeforeEach
    public void setUp() throws Exception {
        configHelper = new GoConfigFileHelper();
        configHelper.usingCruiseConfigDao(goConfigDao);
        configHelper.onSetUp();
        configHelper.addPipelineWithGroup(GROUP_NAME, PIPELINE_NAME, STAGE_NAME, JOB_NAME);
        configHelper.addSecurityWithAdminConfig();
        dbHelper.onSetUp();
    }

    @AfterEach
    public void tearDown() throws Exception {
        configHelper.onTearDown();
        dbHelper.onTearDown();
    }

    @Test
    public void shouldReturnTrueIfUserHasViewPermission() {
        configHelper.setViewPermissionForGroup(GROUP_NAME, VIEWER);
        assertThat(securityService.hasViewPermissionForGroup(new Username(VIEWER), GROUP_NAME)).isTrue();
    }

    @Test
    public void userShouldNotHaveViewPermissionToGroupWithNoAuth() {
        assertThat(securityService.hasViewPermissionForGroup(new Username(VIEWER), GROUP_NAME)).isEqualTo(false);
    }

    @Test
    public void userShouldHavePermissionIfAGroupAdmin() {
        configHelper.setAdminPermissionForGroup(GROUP_NAME, PIPELINE_ADMIN);
        assertThat(securityService.hasViewPermissionForGroup(new Username(PIPELINE_ADMIN), GROUP_NAME)).isTrue();
        assertThat(securityService.hasOperatePermissionForGroup(new Username(PIPELINE_ADMIN), GROUP_NAME)).isTrue();
        assertThat(securityService.hasOperatePermissionForPipeline(new Username(PIPELINE_ADMIN), PIPELINE_NAME)).isTrue();
        assertThat(securityService.hasViewPermissionForPipeline(Username.valueOf(PIPELINE_ADMIN), PIPELINE_NAME)).isTrue();
        assertThat(securityService.hasViewPermissionForPipeline(new Username(cis(PIPELINE_ADMIN)), PIPELINE_NAME)).isTrue();
        assertThat(securityService.hasOperatePermissionForStage(new Username(PIPELINE_ADMIN), PIPELINE_NAME, STAGE_NAME)).isTrue();
    }

    @Test
    public void shouldNotGiveOperatePermissionsToAViewOnlyUser() {
        String viewOnly = "view_only";
        configHelper.setViewPermissionForGroup(GROUP_NAME, viewOnly);

        assertThat(securityService.hasViewPermissionForGroup(new Username(viewOnly), GROUP_NAME)).isTrue();
        assertThat(securityService.hasOperatePermissionForGroup(new Username(viewOnly), GROUP_NAME)).isFalse();
        assertThat(securityService.hasOperatePermissionForPipeline(new Username(viewOnly), PIPELINE_NAME)).isFalse();
        assertThat(securityService.hasViewPermissionForPipeline(Username.valueOf(viewOnly), PIPELINE_NAME)).isTrue();
        assertThat(securityService.hasOperatePermissionForStage(new Username(viewOnly), PIPELINE_NAME, STAGE_NAME)).isFalse();

        assertThat(securityService.hasViewPermissionForGroup(new Username(viewOnly), GROUP_NAME)).isTrue();
        assertThat(securityService.hasOperatePermissionForGroup(new Username(viewOnly), GROUP_NAME)).isFalse();
        assertThat(securityService.hasOperatePermissionForPipeline(new Username(viewOnly), PIPELINE_NAME)).isFalse();
        assertThat(securityService.hasViewPermissionForPipeline(Username.valueOf(viewOnly), PIPELINE_NAME)).isTrue();
        assertThat(securityService.hasOperatePermissionForStage(new Username(viewOnly), PIPELINE_NAME, STAGE_NAME)).isFalse();
    }

    @Test
    public void userShouldHavePermissionToOperateOnAStageIfAGroupAdmin() {
        configHelper.setAdminPermissionForGroup(GROUP_NAME, PIPELINE_ADMIN);
        configHelper.setOperatePermissionForGroup(GROUP_NAME, OPERATOR);
        configHelper.setOperatePermissionForStage(PIPELINE_NAME, STAGE_NAME, OPERATOR);
        assertThat(securityService.hasOperatePermissionForStage(new Username(PIPELINE_ADMIN), PIPELINE_NAME, STAGE_NAME)).isTrue();
    }

    @Test
    public void userShouldNotHaveOperatePermissionToGroupWithNoAuth() {
        assertThat(securityService.hasOperatePermissionForGroup(new Username(OPERATOR), GROUP_NAME)).isEqualTo(false);
    }

    @Test
    public void userShouldNotHaveOperatePermissionToStageInGroupWithNoAuth_WhenStageOperatePermissionsAreNotDefined() {
        assertThat(securityService.hasOperatePermissionForStage(new Username(VIEWER), PIPELINE_NAME, STAGE_NAME)).isFalse();
        assertThat(securityService.hasOperatePermissionForStage(new Username(OPERATOR), PIPELINE_NAME, STAGE_NAME)).isFalse();
    }

    @Test
    public void operatePermissionOfStageIsNotInfluencedByDefaultPermissions_ForGroupsWithNoAuthDefined_ButWithStageOperatePermissionsDefined() {
        configHelper.setOperatePermissionForStage(PIPELINE_NAME, STAGE_NAME, OPERATOR);

        assertThat(securityService.hasOperatePermissionForStage(new Username(VIEWER), PIPELINE_NAME, STAGE_NAME)).isFalse();
        assertThat(securityService.hasOperatePermissionForStage(new Username(OPERATOR), PIPELINE_NAME, STAGE_NAME)).isTrue();
    }

    @Test
    public void shouldGiveTheGroupsModifiableByAdmin() {
        configHelper.addAdmins("admin");
        configHelper.addPipelineWithGroup("newGroup", "newPipeline", "newStage", "newJob");
        List<String> groups = securityService.modifiableGroupsForUser(new Username(cis("admin")));
        assertThat(groups).contains(GROUP_NAME, "newGroup");
    }

    @Test
    public void shouldGiveTheGroupsModifiableByAGroupAdmin() {
        configHelper.addPipelineWithGroup("newGroup", "newPipeline", "newStage", "newJob");
        configHelper.setAdminPermissionForGroup("newGroup", "groupAdmin");
        List<String> groups = securityService.modifiableGroupsForUser(new Username(cis("groupAdmin")));
        assertThat(groups).contains("newGroup");
    }

    @Test
    public void shouldGiveAllTheGroupsForAUserWhoIsAnAdminAndAGroupAdmin() {
        configHelper.addAdmins("admin");
        configHelper.addPipelineWithGroup("newGroup", "newPipeline", "newStage", "newJob");
        configHelper.setAdminPermissionForGroup("newGroup", "admin");
        List<String> groups = securityService.modifiableGroupsForUser(new Username(cis("admin")));
        assertThat(groups).contains(GROUP_NAME, "newGroup");
    }

    @Test
    public void shouldNotGiveAnyGroupsForAUserWhoIsNotAnAdminOrAGroupAdmin() {
        configHelper.addAdmins("admin");
        configHelper.addPipelineWithGroup("newGroup", "newPipeline", "newStage", "newJob");
        configHelper.setAdminPermissionForGroup("newGroup", "groupAdmin");
        List<String> groups = securityService.modifiableGroupsForUser(new Username(cis("loser")));
        assertThat(groups.isEmpty()).isTrue();
    }

    @Test
    public void shouldReturnTrueIfUserHasViewOrOperatePermissionForPipeline() {
        configHelper.setViewPermissionForGroup(GROUP_NAME, VIEWER);
        assertThat(securityService.hasViewOrOperatePermissionForPipeline(new Username(cis(VIEWER)), PIPELINE_NAME)).isTrue();

        configHelper.setOperatePermissionForGroup(GROUP_NAME, OPERATOR);
        assertThat(securityService.hasViewOrOperatePermissionForPipeline(new Username(cis(OPERATOR)), PIPELINE_NAME)).isTrue();
    }

    @Test
    public void shouldReturnFalseIfUserDoesNotHaveViewPermission() {
        configHelper.setViewPermissionForGroup(GROUP_NAME, VIEWER);
        assertThat(securityService.hasViewPermissionForGroup(new Username(HACKER), GROUP_NAME)).isFalse();
    }

    @Test
    public void shouldDenyPermissionToNonAdminWhenPipelineDoesNotExist() {
        // A pipeline missing from current config (deleted/renamed/moved) can no longer be resolved to a group,
        // so we cannot confirm the user was authorized: fail closed for non-admins.
        assertThat(securityService.hasViewPermissionForPipeline(Username.valueOf(VIEWER), "noSuchAPipeline")).isFalse();
        assertThat(securityService.hasOperatePermissionForPipeline(new Username(OPERATOR), "noSuchAPipeline")).isFalse();
        assertThat(securityService.hasAdminPermissionForPipeline(new Username(VIEWER), "noSuchAPipeline")).isFalse();
    }

    @Test
    public void shouldGrantBreakGlassAccessToSuperAdminWhenPipelineDoesNotExist() {
        // Super-admins retain access to a deleted pipeline's data (history, console logs, comments) as break-glass.
        assertThat(securityService.hasViewPermissionForPipeline(new Username(ADMIN), "noSuchAPipeline")).isTrue();
        assertThat(securityService.hasOperatePermissionForPipeline(new Username(ADMIN), "noSuchAPipeline")).isTrue();
        assertThat(securityService.hasAdminPermissionForPipeline(new Username(ADMIN), "noSuchAPipeline")).isTrue();
    }

    @Test
    public void shouldGrantAccessToMissingPipelineWhenSecurityIsDisabled() {
        configHelper.turnOffSecurity();
        assertThat(securityService.hasViewPermissionForPipeline(Username.valueOf(VIEWER), "noSuchAPipeline")).isTrue();
        assertThat(securityService.hasOperatePermissionForPipeline(new Username(OPERATOR), "noSuchAPipeline")).isTrue();
    }

    @Test
    public void shouldDenyPermissionToNonAdminWhenGroupDoesNotExist() {
        assertThat(securityService.hasViewPermissionForGroup(new Username(VIEWER), "noSuchGroup")).isFalse();
        assertThat(securityService.hasOperatePermissionForGroup(new Username(OPERATOR), "noSuchGroup")).isFalse();
        assertThat(securityService.hasAdminPermissionForGroup(new Username(VIEWER), "noSuchGroup")).isFalse();
    }

    @Test
    public void shouldGrantBreakGlassAccessToSuperAdminWhenGroupDoesNotExist() {
        assertThat(securityService.hasViewPermissionForGroup(new Username(ADMIN), "noSuchGroup")).isTrue();
        assertThat(securityService.hasOperatePermissionForGroup(new Username(ADMIN), "noSuchGroup")).isTrue();
        assertThat(securityService.hasAdminPermissionForGroup(new Username(ADMIN), "noSuchGroup")).isTrue();
    }

    @Test
    public void shouldGrantAccessToMissingGroupWhenSecurityIsDisabled() {
        configHelper.turnOffSecurity();
        assertThat(securityService.hasViewPermissionForGroup(new Username(VIEWER), "noSuchGroup")).isTrue();
        assertThat(securityService.hasOperatePermissionForGroup(new Username(OPERATOR), "noSuchGroup")).isTrue();
    }

    @Test
    public void configuredPipelineViewCheckShouldFilterOutMissingPipelineEvenForSuperAdmin() {
        // The strict "configured pipeline" check is for filtering listings: a missing pipeline is never viewable,
        // not even by a super-admin, so deleted pipelines do not surface in collections.
        assertThat(securityService.hasViewPermissionForConfiguredPipeline(new Username(ADMIN), "noSuchAPipeline")).isFalse();
        assertThat(securityService.hasViewPermissionForConfiguredPipeline(Username.valueOf(VIEWER), "noSuchAPipeline")).isFalse();
    }

    @Test
    public void configuredPipelineViewCheckShouldHonourGroupPermissionForExistingPipeline() {
        configHelper.setViewPermissionForGroup(GROUP_NAME, VIEWER);
        assertThat(securityService.hasViewPermissionForConfiguredPipeline(Username.valueOf(VIEWER), PIPELINE_NAME)).isTrue();
        assertThat(securityService.hasViewPermissionForConfiguredPipeline(Username.valueOf(HACKER), PIPELINE_NAME)).isFalse();
    }

    @Test
    public void deniedViewForPipelineShouldReportTheReasonInASingleCall() {
        configHelper.setViewPermissionForGroup(GROUP_NAME, VIEWER);
        // allowed -> empty
        assertThat(securityService.deniedViewForPipeline(Username.valueOf(VIEWER), PIPELINE_NAME)).isEmpty();
        // exists, but no permission -> 403
        assertThat(securityService.deniedViewForPipeline(Username.valueOf(HACKER), PIPELINE_NAME)).contains(SecurityService.Denial.FORBIDDEN);
        // missing pipeline, non-admin -> 403 (do not reveal existence)
        assertThat(securityService.deniedViewForPipeline(Username.valueOf(VIEWER), "noSuchAPipeline")).contains(SecurityService.Denial.FORBIDDEN);
        // missing pipeline, super-admin -> 404 (entitled to know it is gone)
        assertThat(securityService.deniedViewForPipeline(new Username(ADMIN), "noSuchAPipeline")).contains(SecurityService.Denial.NOT_FOUND);
    }

    @Test
    public void deniedForMissingPipelineShouldBeNotFoundWhenSecurityIsDisabled() {
        configHelper.turnOffSecurity();
        assertThat(securityService.deniedViewForPipeline(Username.valueOf(VIEWER), "noSuchAPipeline")).contains(SecurityService.Denial.NOT_FOUND);
        assertThat(securityService.deniedOperateForPipeline(new Username(OPERATOR), "noSuchAPipeline")).contains(SecurityService.Denial.NOT_FOUND);
        assertThat(securityService.deniedAdminForPipeline(new Username(OPERATOR), "noSuchAPipeline")).contains(SecurityService.Denial.NOT_FOUND);
    }

    @Test
    public void deniedOperateAndAdminForPipelineShouldReportTheReason() {
        configHelper.setOperatePermissionForGroup(GROUP_NAME, OPERATOR);
        assertThat(securityService.deniedOperateForPipeline(new Username(OPERATOR), PIPELINE_NAME)).isEmpty();
        assertThat(securityService.deniedOperateForPipeline(new Username(VIEWER), PIPELINE_NAME)).contains(SecurityService.Denial.FORBIDDEN);
        assertThat(securityService.deniedOperateForPipeline(new Username(VIEWER), "noSuchAPipeline")).contains(SecurityService.Denial.FORBIDDEN);
        assertThat(securityService.deniedOperateForPipeline(new Username(ADMIN), "noSuchAPipeline")).contains(SecurityService.Denial.NOT_FOUND);

        assertThat(securityService.deniedAdminForPipeline(new Username(ADMIN), PIPELINE_NAME)).isEmpty();
        assertThat(securityService.deniedAdminForPipeline(new Username(VIEWER), PIPELINE_NAME)).contains(SecurityService.Denial.FORBIDDEN);
        assertThat(securityService.deniedAdminForPipeline(new Username(VIEWER), "noSuchAPipeline")).contains(SecurityService.Denial.FORBIDDEN);
        assertThat(securityService.deniedAdminForPipeline(new Username(ADMIN), "noSuchAPipeline")).contains(SecurityService.Denial.NOT_FOUND);
    }

    @Test
    public void hasAdminPermissionsForGroupShouldDenyAnUnknownGroupUnlessSuperAdmin() {
        assertThat(securityService.hasAdminPermissionForGroup(Username.valueOf(VIEWER), "noSuchGroup")).isFalse();
        assertThat(securityService.hasAdminPermissionForGroup(new Username(ADMIN), "noSuchGroup")).isTrue();       // break-glass short-circuit
    }

    @Test
    public void hasAdminPermissionsForGroupShouldAllowEveryoneWhenSecurityIsDisabled() {
        configHelper.turnOffSecurity();
        assertThat(securityService.hasAdminPermissionForGroup(Username.valueOf(VIEWER), GROUP_NAME)).isTrue();
        assertThat(securityService.hasAdminPermissionForGroup(Username.valueOf(VIEWER), "noSuchGroup")).isTrue();
    }

    @Test
    public void deniedAdminForGroupShouldReportTheReasonConsistentlyWithDeniedAdminForPipeline() {
        configHelper.setAdminPermissionForGroup(GROUP_NAME, PIPELINE_ADMIN);
        // existing group
        assertThat(securityService.deniedAdminForGroup(new Username(PIPELINE_ADMIN), GROUP_NAME)).isEmpty();                       // group admin -> allowed
        assertThat(securityService.deniedAdminForGroup(Username.valueOf(VIEWER), GROUP_NAME)).contains(SecurityService.Denial.FORBIDDEN);
        // absent group: 3-way, just like deniedAdminForPipeline
        assertThat(securityService.deniedAdminForGroup(Username.valueOf(VIEWER), "noSuchGroup")).contains(SecurityService.Denial.FORBIDDEN);  // non-admin -> hide existence
        assertThat(securityService.deniedAdminForGroup(new Username(ADMIN), "noSuchGroup")).contains(SecurityService.Denial.NOT_FOUND);       // super-admin -> entitled to know
    }

    @Test
    public void shouldReturnTrueForSuperAdminIfPipelineExists() {
        assertThat(securityService.hasAdminPermissionForPipeline(new Username(ADMIN), PIPELINE_NAME)).isTrue();
    }

    @Test
    public void shouldReturnTrueForGroupAdminForPipeline() {
        configHelper.setAdminPermissionForGroup(GROUP_NAME, PIPELINE_ADMIN);
        assertThat(securityService.hasAdminPermissionForPipeline(new Username(PIPELINE_ADMIN), PIPELINE_NAME)).isTrue();
    }

    @Test
    public void shouldReturnFalseForNonAdminUserForPipeline() {
        assertThat(securityService.hasAdminPermissionForPipeline(new Username(VIEWER), PIPELINE_NAME)).isFalse();
    }

    @Test
    public void shouldNotCheckViewPermissionIfSecurityIsTurnedOff() {
        configHelper.turnOffSecurity();
        configHelper.setViewPermissionForGroup(GROUP_NAME, VIEWER);
        assertThat(securityService.hasViewPermissionForGroup(new Username(HACKER), GROUP_NAME)).isTrue();
    }

    @Test
    public void shouldNotCheckOperationPermissionIfSecurityIsTurnedOff() {
        configHelper.turnOffSecurity();
        configHelper.setOperatePermissionForGroup(GROUP_NAME, OPERATOR);
        assertThat(securityService.hasOperatePermissionForGroup(new Username(HACKER), GROUP_NAME)).isTrue();
    }

    @Test
    public void shouldReturnTrueIfUserHasOperatePermission() {
        configHelper.setOperatePermissionForGroup(GROUP_NAME, OPERATOR);
        assertThat(securityService.hasOperatePermissionForGroup(new Username(OPERATOR), GROUP_NAME)).isTrue();
    }

    @Test
    public void shouldGrantAdminViewPermissionForAllGroups() {
        configHelper.setViewPermissionForGroup(GROUP_NAME, VIEWER);
        assertThat(securityService.hasViewPermissionForGroup(new Username(ADMIN), GROUP_NAME)).isTrue();
    }

    @Test
    public void shouldGrantAdminOperatePermissionForAllGroups() {
        configHelper.setOperatePermissionForGroup(GROUP_NAME, OPERATOR);
        configHelper.addAuthorizedUserForStage(PIPELINE_NAME, STAGE_NAME, OPERATOR);
        assertThat(securityService.hasOperatePermissionForGroup(new Username(ADMIN), GROUP_NAME)).isTrue();
    }

    @Test
    public void hasAdminPermissionsForGroup_shouldBeTrueForASuperAdmin() {
        configHelper.addAdmins("root");
        assertThat(securityService.hasAdminPermissionForGroup(new Username(cis("root")), GROUP_NAME)).isTrue();
    }

    @Test
    public void hasAdminPermissionsForGroup_shouldBeTrueForAGroupAdmin() {
        configHelper.setAdminPermissionForGroup(GROUP_NAME, OPERATOR);
        assertThat(securityService.hasAdminPermissionForGroup(new Username(cis(OPERATOR)), GROUP_NAME)).isTrue();
    }

    @Test
    public void hasAdminPermissionsForGroup_shouldBeFalseForANonGroupAdmin() {
        assertThat(securityService.hasAdminPermissionForGroup(new Username(cis("some-unauthorized-user")), GROUP_NAME)).isFalse();
    }

    @Test
    public void shouldGrantAdminOperatePermissionForAllStages() {
        configHelper.setOperatePermissionForGroup(GROUP_NAME, OPERATOR);
        configHelper.addAuthorizedUserForStage(PIPELINE_NAME, STAGE_NAME, OPERATOR);
        assertThat(securityService.hasOperatePermissionForStage(new Username(ADMIN), PIPELINE_NAME, STAGE_NAME)).isTrue();
    }

    @Test
    public void shouldNotHaveOperatePermissionsOnStagesThatDoNotExist() {
        assertThat(securityService.hasOperatePermissionForStage(new Username("raghu"), PIPELINE_NAME, "doesnt-exist")).isFalse();
    }

    @Test
    public void shouldNotHaveOperatePermissionsOnPipelinesThatDoNotExist() {
        assertThat(securityService.hasOperatePermissionForStage(new Username("raghu"), "doesnt-exists", "doesnt-exist")).isFalse();
    }

    @Test
    public void shouldNotGrantOperatePermissionToAnyoneOnStagesThatDoNotExist() {
        assertThat(securityService.hasOperatePermissionForStage(new Username(ADMIN), PIPELINE_NAME, "doesnt-exist")).isFalse();
        assertThat(securityService.hasOperatePermissionForStage(new Username(ADMIN), "doesnt-exists", "doesnt-exist")).isFalse();
        configHelper.turnOffSecurity();
        assertThat(securityService.hasOperatePermissionForStage(new Username("raghu"), "doesnt-exists", "doesnt-exist")).isFalse();
    }

    @Test
    public void shouldOnlyRevealStagesMissingFromConfigToSuperAdmins() {
        assertThat(securityService.deniedOperateForStage(new Username(ADMIN), PIPELINE_NAME, STAGE_NAME)).isEmpty();
        assertThat(securityService.deniedOperateForStage(new Username(ADMIN), PIPELINE_NAME, "doesnt-exist")).contains(SecurityService.Denial.NOT_FOUND);
        assertThat(securityService.deniedOperateForStage(new Username(ADMIN), "doesnt-exists", "doesnt-exist")).contains(SecurityService.Denial.NOT_FOUND);
        assertThat(securityService.deniedOperateForStage(new Username("raghu"), PIPELINE_NAME, STAGE_NAME)).contains(SecurityService.Denial.FORBIDDEN);
        assertThat(securityService.deniedOperateForStage(new Username("raghu"), PIPELINE_NAME, "doesnt-exist")).contains(SecurityService.Denial.FORBIDDEN);
        configHelper.turnOffSecurity();
        assertThat(securityService.deniedOperateForStage(new Username("raghu"), PIPELINE_NAME, STAGE_NAME)).isEmpty();
        assertThat(securityService.deniedOperateForStage(new Username("raghu"), PIPELINE_NAME, "doesnt-exist")).contains(SecurityService.Denial.NOT_FOUND);
    }

    @Test
    public void shouldReturnTrueIfUserIsAuthorizedToViewAnyOfTheTemplatesListed() {
        String templateAdmin = "template-admin-1";
        Authorization authorization = new Authorization(new AdminsConfig(new AdminUser(cis(templateAdmin))));
        configHelper.addTemplate("pipeline-name", authorization, "stage-name");

        boolean isAuthorized = securityService.hasAdminPermissionForSomeTemplate(new Username(cis(templateAdmin)));

        assertThat(isAuthorized).isTrue();
    }

    @Test
    public void shouldReturnTrueIfUserIsTemplateAdminAndCanEditTemplate() {
        String templateAdmin = "template-admin-1";
        Authorization authorization = new Authorization(new AdminsConfig(new AdminUser(cis(templateAdmin))));
        CaseInsensitiveString templateName = cis("pipeline-name");
        configHelper.addTemplate("pipeline-name", authorization, "stage-name");

        boolean isAuthorized = securityService.hasAdminPermissionForTemplate(new Username(cis(templateAdmin)), templateName);

        assertThat(isAuthorized).isTrue();
    }

    @Test
    public void shouldReturnFalseIfUserIsTemplateAdminAndCannotEditTemplate() {
        String templateAdmin = "template-admin-1";
        String templateAdminNotForThisTemplate = "template-admin-2";
        Authorization authorization = new Authorization(new AdminsConfig(new AdminUser(cis(templateAdmin))));
        CaseInsensitiveString templateName = cis("pipeline-name");
        configHelper.addTemplate("pipeline-name", authorization, "stage-name");

        boolean isAuthorized = securityService.hasAdminPermissionForTemplate(new Username(cis(templateAdminNotForThisTemplate)), templateName);

        assertThat(isAuthorized).isFalse();
    }

    private static final String CONFIG_WITH_2_GROUPS = """
            <cruise schemaVersion='16'>
            <server artifactsdir='artifacts' ><license user="Cruise team internal">E+2WI6OuZ6hQ9wnNZGaiIQzGaLerbJR73qC+4OXlTDhC3Vafq8phXVPjFzUWXzpeBjcyytmQetqKG0TCKSoOhlDKdVrO982jHv7Gal6fz1kD0KbKoNnWo9vwqTEXndOfr+qoVr9KydLtyC3WdpDyjw7fPTBmB/eZmaTHKvZvJHHeYbKsvX8kZPYwhQT6oxbzwylqOPhJAiq6EKxS2S0jk1h0Uy5c07IiE4+y8PmwoElnfl3kpAARHMv40vfxamttp6IljBCuJ2fXQ0rXuukA/jIkv1i78A6dqL0Ii3RAIjRvglVHeI9HT9a0SyOR0eUMorFJJPDoqUnb1TVu/Ij3EQ==</license>
                <security>
             <passwordFile path="/home/cruise/admins.properties"/>
                  <roles>
                    <role name="simple" >
                       <user>admin</user>
                       <user>pavan</user>
                    </role>
                  </roles>
                  <admins>
                       <user>raghu</user>
                       <user>jumble</user>
                  </admins>
                </security>
            </server>
            <pipelines group="first">
             <authorization>
                    <view>
                       <user>admin</user>
                    </view>
                </authorization><pipeline name='pipeline1'>
                <materials>
                  <svn url ="svnurl"/>
                </materials>
              <stage name='mingle'>
                <jobs>
                  <job name='cardlist'><tasks><exec command='echo'><runif status='passed' /></exec></tasks></job>
                </jobs>
              </stage>
            </pipeline>
            <pipeline name='pipeline2'>
                <materials>
                  <svn url ="svnurl"/>
                </materials>
              <stage name='mingle'>
                <jobs>
                  <job name='cardlist'><tasks><exec command='echo'><runif status='passed' /></exec></tasks></job>
                </jobs>
              </stage>
            </pipeline>
            </pipelines>
            <pipelines group='second'>
             <authorization>
                    <view>
                       <user>pavan</user>
                    </view>
                </authorization><pipeline name='pipeline3'>
                <materials>
                  <svn url ="svnurl"/>
                </materials>
              <stage name='mingle'>
                <jobs>
                  <job name='cardlist'><tasks><exec command='echo'><runif status='passed' /></exec></tasks></job>
                </jobs>
              </stage>
            </pipeline>
            </pipelines>
            </cruise>
            """;
}
