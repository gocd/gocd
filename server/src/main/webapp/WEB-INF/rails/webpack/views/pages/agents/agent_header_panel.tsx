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

import classNames from "classnames/bind";
import {ApiResult} from "helpers/api_request_builder";
import {MithrilViewComponent} from "jsx/mithril-component";
import m from "mithril";
import {AgentConfigState} from "models/agents/agents";
import {EnvironmentsService, ResourcesService} from "models/agents/agents_crud";
import {StaticAgentsVM} from "models/agents/agents_vm";
import * as Buttons from "views/components/buttons";
import {ButtonGroup} from "views/components/buttons";
import {FlashMessageModelWithTimeout} from "views/components/flash_message";
import {SearchField} from "views/components/forms/input_fields";
import {KeyValuePair} from "views/components/key_value_pair";
import {EnvironmentsDropdownButton} from "views/pages/agents/environment_dropdown_button";
import {ResourcesDropdownButton} from "views/pages/agents/resources_dropdown_button";
import {ConfirmationDialog} from "views/pages/pipeline_activity/confirmation_modal";
import style from "./index.scss";

const classnames = classNames.bind(style);

interface AgentHeaderPanelAttrs {
  agentsVM: StaticAgentsVM;
  onEnable: (e: MouseEvent) => Promise<any>;
  onDisable: (e: MouseEvent) => Promise<any>;
  onDelete: (e: MouseEvent) => Promise<any>;
  flashMessage: FlashMessageModelWithTimeout;
  updateEnvironments: (environmentsToAdd: string[], environmentsToRemove: string[]) => Promise<ApiResult<string>>;
  updateResources: (resourcesToAdd: string[], resourcesToRemove: string[]) => Promise<ApiResult<string>>;
}

export class AgentHeaderPanel extends MithrilViewComponent<AgentHeaderPanelAttrs> {
  view(vnode: m.Vnode<AgentHeaderPanelAttrs, this>) {
    const agentsVM     = vnode.attrs.agentsVM;
    const pendingCount = agentsVM.selectedPendingAgents().length;
    const onlyPending  = pendingCount > 0 && pendingCount === agentsVM.selectedAgentsUUID().length;
    return (<div class={style.headerPanel}>
      <div class={style.leftContainer}>
        <ButtonGroup>
          <Buttons.Primary data-test-id="enable-agents"
                           disabled={AgentHeaderPanel.isNoneSelected(agentsVM)}
                           title={onlyPending ? "Approve & enable agent to receive new work" : "Allow agents to be given work"}
                           onclick={(e: MouseEvent) => AgentHeaderPanel.enable(e, vnode)}>ENABLE</Buttons.Primary>
          <Buttons.Primary data-test-id="disable-agents"
                           disabled={AgentHeaderPanel.isNoneSelected(agentsVM)}
                           title={onlyPending ? "Approve agents, without giving them work until they are enabled" : "Stop giving agents new work. Running jobs will complete."}
                           onclick={(e: MouseEvent) => AgentHeaderPanel.disable(e, vnode)}>{onlyPending ? "APPROVE AS DISABLED" : "DISABLE"}</Buttons.Primary>
          <Buttons.Primary data-test-id="delete-agents"
                           disabled={AgentHeaderPanel.isNoneSelected(agentsVM) || pendingCount > 0}
                           title={pendingCount > 0 ? "Pending agents cannot be deleted" : "Delete agents, which must be disabled and not building"}
                           onclick={(e: MouseEvent) => AgentHeaderPanel.delete(e, vnode)}>DELETE</Buttons.Primary>
          <EnvironmentsDropdownButton show={agentsVM.showEnvironments}
                                      agentsVM={agentsVM}
                                      updateEnvironments={vnode.attrs.updateEnvironments}
                                      flashMessage={vnode.attrs.flashMessage}
                                      service={new EnvironmentsService()}/>
          <ResourcesDropdownButton show={agentsVM.showResources}
                                   agentsVM={agentsVM}
                                   updateResources={vnode.attrs.updateResources}
                                   flashMessage={vnode.attrs.flashMessage}
                                   service={new ResourcesService()}/>
        </ButtonGroup>

        <KeyValuePair inline={true} data={new Map(
          [
            ["Total", this.span(agentsVM.list().length)],
            ["Pending", this.span(agentsVM.filterBy(AgentConfigState.Pending).length)],
            ["Enabled", this.span(agentsVM.filterBy(AgentConfigState.Enabled).length, style.enabled)],
            ["Disabled", this.span(agentsVM.filterBy(AgentConfigState.Disabled).length, style.disabled)]
          ])
        }/>
      </div>

      <SearchField placeholder="Filter Agents" label="Search for agents" property={agentsVM.filterText}/>
    </div>);
  }

  private static enable(e: MouseEvent, vnode: m.Vnode<AgentHeaderPanelAttrs>) {
    const pendingCount = vnode.attrs.agentsVM.selectedPendingAgents().length;
    if (pendingCount === 0) {
      return vnode.attrs.onEnable(e);
    }

    new ConfirmationDialog("Approve and enable agents?",
                           <div>
                             This will approve {AgentHeaderPanel.pluralize(pendingCount, "pending agent")}. Approved
                             agents can be given work, and have normal agent privileges. Leave agents in pending state if
                             you do not trust them.
                           </div>,
                           () => vnode.attrs.onEnable(e)).render();
  }

  private static disable(e: MouseEvent, vnode: m.Vnode<AgentHeaderPanelAttrs>) {
    const pendingCount = vnode.attrs.agentsVM.selectedPendingAgents().length;
    if (pendingCount === 0) {
      return vnode.attrs.onDisable(e);
    }

    new ConfirmationDialog("Approve agents as disabled?",
                           <div>
                             This will approve {AgentHeaderPanel.pluralize(pendingCount, "pending agent")}. While
                             disabled, agents are not given work, but they are still considered approved, and have normal
                             agent privileges. Leave agents in pending state if you do not trust them.
                           </div>,
                           () => vnode.attrs.onDisable(e)).render();
  }

  private static delete(e: MouseEvent, vnode: m.Vnode<AgentHeaderPanelAttrs>) {
    const count = vnode.attrs.agentsVM.selectedAgentsUUID().length;
    new ConfirmationDialog("Delete agents?",
                           <div>This will delete {AgentHeaderPanel.pluralize(count, "agent")}.</div>,
                           () => vnode.attrs.onDelete(e)).render();
  }

  private static pluralize(count: number, noun: string) {
    return `${count} ${noun}${count > 1 ? "s" : ""}`;
  }

  private static isNoneSelected(agentsVM: StaticAgentsVM) {
    return agentsVM.selectedAgentsUUID().length === 0;
  }

  private span(count: number, className: string = ""): m.Children {
    return <span class={classnames(style.count, className)}>{count}</span>;
  }
}
