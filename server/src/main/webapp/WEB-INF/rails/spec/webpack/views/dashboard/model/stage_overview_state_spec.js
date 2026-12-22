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
import state from "views/dashboard/models/stage_overview_state";

describe("Stage Overview State", () => {
  const StageOverviewState = state.StageOverviewState;

  afterEach(() => StageOverviewState.hide());

  function fakeModel(name) {
    return {name, stopRepeater: jasmine.createSpy(`stopRepeater-${name}`)};
  }

  it("should accept a model loaded for the currently open stage overview", () => {
    const id = StageOverviewState.show("pipeline", 1, "stage", 1);
    const model = fakeModel("current");

    StageOverviewState.setModelIfCurrent(id, model);

    expect(StageOverviewState.model()).toBe(model);
    expect(model.stopRepeater).not.toHaveBeenCalled();
  });

  it("should discard a model that arrives after a different stage overview was opened", () => {
    const firstId = StageOverviewState.show("Security-Checks", 1, "check", 1);
    const secondId = StageOverviewState.show("build-windows", 8760, "build-non-server", 1);
    const first = fakeModel("first");
    const second = fakeModel("second");

    // responses arrive out of order
    StageOverviewState.setModelIfCurrent(secondId, second);
    StageOverviewState.setModelIfCurrent(firstId, first);

    expect(StageOverviewState.model()).toBe(second);
    expect(StageOverviewState.isOpen("build-windows", 8760, "build-non-server", 1)).toBe(true);
    expect(first.stopRepeater).toHaveBeenCalled();
    expect(second.stopRepeater).not.toHaveBeenCalled();
  });

  it("should discard a model for a previous stage overview even before the current one has loaded", () => {
    const firstId = StageOverviewState.show("Security-Checks", 1, "check", 1);
    StageOverviewState.show("build-windows", 8760, "build-non-server", 1);
    const first = fakeModel("first");

    StageOverviewState.setModelIfCurrent(firstId, first);

    expect(StageOverviewState.model()).toBeUndefined();
    expect(first.stopRepeater).toHaveBeenCalled();
  });

  it("should discard a model that arrives after the stage overview was closed", () => {
    const id = StageOverviewState.show("pipeline", 1, "stage", 1);
    StageOverviewState.hide();
    const model = fakeModel("closed");

    StageOverviewState.setModelIfCurrent(id, model);

    expect(StageOverviewState.model()).toBeUndefined();
    expect(model.stopRepeater).toHaveBeenCalled();
  });
});
