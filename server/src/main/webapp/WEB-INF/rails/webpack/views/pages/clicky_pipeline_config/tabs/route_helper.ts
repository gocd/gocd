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

import m from "mithril";
import {PipelineConfig} from "models/pipeline_configs/pipeline_config";
import {TemplateConfig} from "models/pipeline_configs/template_config";
import {PipelineConfigRouteParams, RouteInfo} from "views/pages/clicky_pipeline_config/tab_handler";

export interface OldNewName {
  old: string;
  new: string;
}

export interface PipelineEntityRename {
  stage?: OldNewName;
  job?: OldNewName;
}

export class PipelineConfigSPARouteHelper {
  static routeInfo(): RouteInfo<PipelineConfigRouteParams> {
    return {route: m.route.get(), params: m.route.param()};
  }

  static getPossibleRenames(pipelineConfig: PipelineConfig | TemplateConfig) {
    const entityNames: PipelineEntityRename = {};

    const routeInfo = PipelineConfigSPARouteHelper.routeInfo();
    if (routeInfo.params.stage_name) {
      const stage = pipelineConfig.stages().items!.find(x => {
        return x.getOriginalName() === routeInfo.params.stage_name;
      })!;

      entityNames.stage = {
        old: stage.getOriginalName(),
        new: stage.name()
      };
    }

    if (routeInfo.params.job_name) {
      const stage = pipelineConfig.stages().items!.find(stage => {
        return stage.getOriginalName() === routeInfo.params.stage_name;
      })!;

      const job = stage.jobs().items!.find(job => {
        return job.getOriginalName() === routeInfo.params.job_name;
      })!;

      entityNames.job = {
        old: job.getOriginalName(),
        new: job.name()
      };
    }

    return entityNames;
  }

  // The route's info, if the pipeline has the stage or job (if any) the route is for, by its saved or unsaved name.
  // After saving a renamed stage or job, Mithril only changes the route to its new name on its next tick.
  static routeInfoIfExists(pipelineConfig: PipelineConfig | TemplateConfig): RouteInfo<PipelineConfigRouteParams> | undefined {
    const routeInfo = PipelineConfigSPARouteHelper.routeInfo();
    return PipelineConfigSPARouteHelper.routedEntityExists(pipelineConfig, routeInfo.params) ? routeInfo : undefined;
  }

  static updateRouteIfEntityRenamed(entityNames: PipelineEntityRename) {
    const routeInfo = PipelineConfigSPARouteHelper.routeInfo();
    let route       = routeInfo.route;

    if (entityNames.stage) {
      route = route.replace(entityNames.stage.old, entityNames.stage.new);
    }

    if (entityNames.job) {
      route = route.replace(entityNames.job.old, entityNames.job.new);
    }

    m.route.set(route);
  }

  private static routedEntityExists(pipelineConfig: PipelineConfig | TemplateConfig, params: PipelineConfigRouteParams) {
    if (!params.stage_name) {
      return true;
    }

    const isNamed = (entity: { name: () => string, getOriginalName: () => string }, name: string) => {
      return entity.getOriginalName() === name || entity.name() === name;
    };

    const stage = Array.from(pipelineConfig.stages()).find(s => isNamed(s, params.stage_name!));
    if (!stage) {
      return false;
    }

    return !params.job_name || Array.from(stage.jobs()).some(j => isNamed(j, params.job_name!));
  }
}
