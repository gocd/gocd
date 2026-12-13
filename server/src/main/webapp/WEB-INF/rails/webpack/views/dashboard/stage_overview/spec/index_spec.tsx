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
import Stream from "mithril/stream";
import {Agents} from "../../../../models/agents/agents";
import {TestHelper} from "../../../pages/spec/test_helper";
import {StageOverview} from "../index";
import {StageInstance} from "../models/stage_instance";
import {StageOverviewViewModel} from "../models/stage_overview_view_model";
import {StageState} from "../models/types";
import {TestData} from "./test_data";

describe("Stage Overview Widget", () => {
  const helper = new TestHelper();
  const pipelineName = "build-linux";
  const pipelineCounter = 123456789;
  const stageName = "build-and-run-jasmine-specs";
  const stageCounter = 1;

  afterEach(() => {
    helper.unmount();
  });

  it("should render spinner when there is no stage overview", () => {
    mount(pipelineName, pipelineCounter, stageName, stageCounter, undefined);

    expect(helper.byTestId('stage-overview-container')).not.toBeInDOM();
    expect(helper.byTestId('stage-overview-container-spinner')).toBeInDOM();
  });

  it("should render stage overview", () => {
    const stageOverviewViewModel = new StageOverviewViewModel(pipelineName, pipelineCounter, stageName, stageCounter, StageInstance.fromJSON(TestData.stageInstanceJSON()), new Agents());
    mount(pipelineName, pipelineCounter, stageName, stageCounter, stageOverviewViewModel);

    expect(helper.byTestId('stage-overview-container')).toBeInDOM();
    expect(helper.byTestId('stage-overview-container-spinner')).not.toBeInDOM();
  });

  describe("horizontal positioning", () => {
    it("should keep the rendered overview on screen from the left, with the arrow following the shift", () => {
      const stageOverviewViewModel = new StageOverviewViewModel(pipelineName, pipelineCounter, stageName, stageCounter, StageInstance.fromJSON(TestData.stageInstanceJSON()), new Agents());
      mount(pipelineName, pipelineCounter, stageName, stageCounter, stageOverviewViewModel);

      const overview = helper.byTestId('stage-overview-container');
      const shift    = 10 - parseFloat(overview.style.left); // natural left offset is 10px with no preceding stages

      expect(overview.getBoundingClientRect().left).not.toBeLessThan(0);
      expect(overview.style.getPropertyValue("--stage-overview-arrow-left")).toBe(`${12 + shift}px`);
    });
  });

  function mount(pipelineName: string, pipelineCounter: string | number, stageName: string, stageCounter: number | string, stageOverviewViewModel: StageOverviewViewModel | undefined) {

    helper.mount(() => {
      const stageInstanceFromDashboard = {
        canOperate: true,
        status:     'passed'
      };

      return <StageOverview pipelineName={pipelineName}
                            pipelineCounter={pipelineCounter}
                            canAdminister={false}
                            stages={[]}
                            templateName={undefined}
                            stageName={stageName}
                            stageCounter={stageCounter}
                            stageInstanceFromDashboard={stageInstanceFromDashboard}
                            stageOverviewVM={Stream(stageOverviewViewModel)}
                            stageStatus={StageState[StageState.Passed]}/>;
    });
  }

});

describe("Stage Overview horizontal positioning", () => {
  it("should not shift when it fits within the viewport", () => {
    expect(StageOverview.leftShiftToFit({left: 100, right: 920}, 1200)).toBe(0);
  });

  it("should shift left only as much as needed to fit within the viewport", () => {
    expect(StageOverview.leftShiftToFit({left: 300, right: 1120}, 1000)).toBe(130);
  });

  it("should never shift past the left edge of the viewport, overflowing to the right instead", () => {
    expect(StageOverview.leftShiftToFit({left: 150, right: 970}, 768)).toBe(140);
    expect(StageOverview.leftShiftToFit({left: 5, right: 825}, 768)).toBe(0);
  });
});
