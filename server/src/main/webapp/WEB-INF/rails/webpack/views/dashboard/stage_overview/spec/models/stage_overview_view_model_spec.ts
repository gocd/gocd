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

import {SparkRoutes} from "helpers/spark_routes";
import {StageOverviewViewModel} from "../../models/stage_overview_view_model";
import {TestData} from "../test_data";

describe("Stage Overview View Model", () => {
  const history = SparkRoutes.getStageHistory("up42", "up42_stage");
  const current = SparkRoutes.getStageInstance("up42", 5, "up42_stage", 1);
  const passed  = SparkRoutes.getStageInstance("up42", 3, "up42_stage", 2);

  let viewModel: StageOverviewViewModel | undefined;

  beforeEach(() => {
    jasmine.Ajax.install();
    respondTo(SparkRoutes.agentsPath(), {_embedded: {agents: []}});
    respondTo(current, TestData.stageInstanceJSON());
  });

  afterEach(() => {
    viewModel?.stopRepeater();
    jasmine.Ajax.uninstall();
  });

  it("should be available before the last passed stage is known when stage is in progress", async () => {
    viewModel = await initialize("Building");

    expect(viewModel!.stageInstance().jobs()).toHaveLength(1);
    expect(viewModel!.lastPassedStageInstance()).toBeUndefined();
    expect(requestsTo(history)).toBe(1);
  });

  it("should load most recent passed stage afterwards when stage is in progress", async () => {
    respondTo(history, {stages: [historyEntry(5, 1, "Unknown"), historyEntry(4, 1, "Failed"), historyEntry(3, 2, "Passed"), historyEntry(2, 1, "Passed")]});
    respondTo(passed, {...TestData.stageInstanceJSON(), pipeline_counter: 3});

    viewModel = await initialize("Building");
    await new Promise<void>((resolve) => viewModel!.lastPassedStageInstance.map((stage) => stage && resolve()));

    expect(requestsTo(passed)).toBe(1);
  });

  it("should not look for last passed stage when stage is completed", async () => {
    viewModel = await initialize("Passed");

    expect(requestsTo(history)).toBe(0);
  });

  function initialize(status: string): Promise<StageOverviewViewModel | undefined> {
    return StageOverviewViewModel.initialize("up42", 5, "up42_stage", 1, status as any, false);
  }

  function historyEntry(pipelineCounter: number, counter: number, result: string) {
    return {pipeline_name: "up42", pipeline_counter: pipelineCounter, name: "up42_stage", counter, result};
  }

  function requestsTo(url: string) {
    return jasmine.Ajax.requests.filter(url).length;
  }

  function respondTo(url: string, body: object) {
    jasmine.Ajax.stubRequest(url).andReturn({status: 200, responseHeaders: {"Content-Type": "application/json"}, responseText: JSON.stringify(body)});
  }
});
