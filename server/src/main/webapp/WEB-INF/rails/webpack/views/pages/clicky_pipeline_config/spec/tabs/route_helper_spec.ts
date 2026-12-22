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

import {PipelineConfig} from "models/pipeline_configs/pipeline_config";
import {PipelineConfigTestData} from "models/pipeline_configs/spec/test_data";
import {PipelineConfigRouteParams} from "views/pages/clicky_pipeline_config/tab_handler";
import {PipelineConfigSPARouteHelper} from "views/pages/clicky_pipeline_config/tabs/route_helper";

describe("PipelineConfigSPARouteHelper", () => {
  describe("routeInfoIfExists", () => {
    const pipelineConfig = () => PipelineConfig.fromJSON(PipelineConfigTestData.withTwoStages());
    let routeInfoSpy: jasmine.Spy;

    beforeEach(() => {
      routeInfoSpy = spyOn(PipelineConfigSPARouteHelper, "routeInfo");
    });

    function exists(config: PipelineConfig, stageName?: string, jobName?: string) {
      const routeInfo = {
        route: "",
        params: {pipeline_name: "Test", stage_name: stageName, job_name: jobName} as PipelineConfigRouteParams
      };
      routeInfoSpy.and.returnValue(routeInfo);
      const result = PipelineConfigSPARouteHelper.routeInfoIfExists(config);
      if (result) {
        expect(result).toBe(routeInfo);
      }
      return !!result;
    }

    it("should exist for the pipeline", () => {
      expect(exists(pipelineConfig())).toBeTrue();
    });

    it("should exist for a stage or job in the pipeline", () => {
      expect(exists(pipelineConfig(), "StageTwo")).toBeTrue();
      expect(exists(pipelineConfig(), "StageTwo", "JobThree")).toBeTrue();
    });

    it("should not exist for a stage or job not in the pipeline", () => {
      expect(exists(pipelineConfig(), "StageThree")).toBeFalse();
      expect(exists(pipelineConfig(), "StageOne", "JobThree")).toBeFalse();
      expect(exists(pipelineConfig(), "StageThree", "JobOne")).toBeFalse();
    });

    it("should exist by either the saved or unsaved name of a stage or job being renamed", () => {
      const config = pipelineConfig();
      const stage  = config.stages().findByName("StageTwo")!;
      stage.name("StageTwoRenamed");
      stage.jobs().findByName("JobThree")!.name("JobThreeRenamed");

      expect(exists(config, "StageTwo", "JobThree")).toBeTrue();
      expect(exists(config, "StageTwoRenamed", "JobThreeRenamed")).toBeTrue();
    });

    it("should not exist by its old name once a renamed stage or job has been saved", () => {
      const json                  = PipelineConfigTestData.withTwoStages();
      json.stages[1].name         = "StageTwoRenamed";
      json.stages[1].jobs[2].name = "JobThreeRenamed";
      const saved                 = PipelineConfig.fromJSON(json);

      // The route only changes to the new names on Mithril's next tick
      expect(exists(saved, "StageTwo")).toBeFalse();
      expect(exists(saved, "StageTwoRenamed", "JobThree")).toBeFalse();
      expect(exists(saved, "StageTwoRenamed", "JobThreeRenamed")).toBeTrue();
    });
  });
});
