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

import {reset, set} from "mockdate";
import {timeFormatter} from "../../../../../helpers/time_formatter";
import {JobState} from "../../../../../models/shared/job_state";
import {JobDurationStrategyHelper} from "../../models/job_duration_strategy_helper";
import {StageInstance} from "../../models/stage_instance";
import {Result} from "../../models/types";
import {TestData} from "../test_data";

const moment = require('moment');

describe("Job Duration Strategy Helper", () => {
  describe("Without Last Passed Stage Instance", () => {
    beforeEach(() => {
      // must mock time because we internally ask moment() for the current date
      // and tests running on virtualized infra can otherwise introduce flakiness
      // of a millisecond or so, leading to random failures
      set("2015-10-15T04:29:00.000Z"); // Back to the Future 2, because, hey, why not?
    });

    afterEach(() => {
      reset();
    });

    it("should return job duration strategy when job is scheduled", () => {
      const job = TestData.stageInstanceJSON().jobs[0];
      const currentTime = new Date();
      const scheduledTime = currentTime.getTime() - (1000 * 60 * 5);

      job.result = Result[Result.Unknown];
      job.job_state_transitions = [
        {
          state:             "Scheduled",
          state_change_time: scheduledTime // scheduled 5 minute ago
        }
      ];

      expect(JobDurationStrategyHelper.getDuration(job, undefined)).toEqual({
        isJobInProgress:                 true,
        waitTimePercentage:              100,
        preparingTimePercentage:         0,
        buildTimePercentage:             0,
        uploadingArtifactTimePercentage: 0,
        unknownTimePercentage:           0,

        waitTimeForDisplay:              "05m 00s",
        preparingTimeForDisplay:         "00s",
        buildTimeForDisplay:             "00s",
        uploadingArtifactTimeForDisplay: "00s",

        totalTimeForDisplay: "unknown",

        totalTime: moment.utc(300000),

        endTimeForDisplay:   "unknown",
        startTimeForDisplay: timeFormatter.format(moment.unix(scheduledTime / 1000))
      });
    });

    it("should return job duration strategy when job is assigned", () => {
      const job = TestData.stageInstanceJSON().jobs[0];
      const currentTime = new Date();
      const scheduledTime = currentTime.getTime() - (1000 * 60 * 10); // 10 mins ago
      const assignedTime = currentTime.getTime() - (1000 * 60 * 5); // 8 mins ago

      job.result = Result[Result.Unknown];
      job.job_state_transitions = [
        {
          state:             "Scheduled",
          state_change_time: scheduledTime
        },
        {
          state:             "Assigned",
          state_change_time: assignedTime
        }
      ];

      expect(JobDurationStrategyHelper.getDuration(job, undefined)).toEqual({
        isJobInProgress:                 true,
        waitTimePercentage:              100,
        preparingTimePercentage:         0,
        buildTimePercentage:             0,
        uploadingArtifactTimePercentage: 0,
        unknownTimePercentage:           0,

        waitTimeForDisplay:              "10m 00s",
        preparingTimeForDisplay:         "00s",
        buildTimeForDisplay:             "00s",
        uploadingArtifactTimeForDisplay: "00s",

        totalTimeForDisplay: "unknown",

        totalTime: moment.utc(600000),

        endTimeForDisplay:   "unknown",
        startTimeForDisplay: timeFormatter.format(moment.unix(scheduledTime / 1000))
      });
    });

    it("should return job duration strategy when job is preparing", () => {
      const job = TestData.stageInstanceJSON().jobs[0];
      const currentTime = new Date();
      const scheduledTime = currentTime.getTime() - (1000 * 60 * 10); // 10 mins ago
      const assignedTime = currentTime.getTime() - (1000 * 60 * 8); // 8 mins ago
      const preparingTime = currentTime.getTime() - (1000 * 60 * 7); // 7 mins ago

      job.result = Result[Result.Unknown];
      job.job_state_transitions = [
        {
          state:             "Scheduled",
          state_change_time: scheduledTime
        },
        {
          state:             "Assigned",
          state_change_time: assignedTime
        },
        {
          state:             "Preparing",
          state_change_time: preparingTime
        }
      ];

      expect(JobDurationStrategyHelper.getDuration(job, undefined)).toEqual({
        isJobInProgress:                 true,
        waitTimePercentage:              30,
        preparingTimePercentage:         70,
        buildTimePercentage:             0,
        uploadingArtifactTimePercentage: 0,
        unknownTimePercentage:           0,

        waitTimeForDisplay:              "03m 00s",
        preparingTimeForDisplay:         "07m 00s",
        buildTimeForDisplay:             "00s",
        uploadingArtifactTimeForDisplay: "00s",

        totalTimeForDisplay: "unknown",

        totalTime: moment.utc(600000),

        endTimeForDisplay:   "unknown",
        startTimeForDisplay: timeFormatter.format(moment.unix(scheduledTime / 1000))
      });
    });

    it("should return job duration strategy when job is building", () => {
      const job = TestData.stageInstanceJSON().jobs[0];
      const currentTime = new Date();
      const scheduledTime = currentTime.getTime() - (1000 * 60 * 10); // 10 mins ago
      const assignedTime = currentTime.getTime() - (1000 * 60 * 8); // 8 mins ago
      const preparingTime = currentTime.getTime() - (1000 * 60 * 7); // 7 mins ago
      const buildingTime = currentTime.getTime() - (1000 * 60 * 5); // 7 mins ago

      job.result = Result[Result.Unknown];
      job.job_state_transitions = [
        {
          state:             "Scheduled",
          state_change_time: scheduledTime
        },
        {
          state:             "Assigned",
          state_change_time: assignedTime
        },
        {
          state:             "Preparing",
          state_change_time: preparingTime
        },
        {
          state:             "Building",
          state_change_time: buildingTime
        }
      ];

      expect(JobDurationStrategyHelper.getDuration(job, undefined)).toEqual({
        isJobInProgress:                 true,
        waitTimePercentage:              30,
        preparingTimePercentage:         20,
        buildTimePercentage:             50,
        uploadingArtifactTimePercentage: 0,
        unknownTimePercentage:           0,

        waitTimeForDisplay:              "03m 00s",
        preparingTimeForDisplay:         "02m 00s",
        buildTimeForDisplay:             "05m 00s",
        uploadingArtifactTimeForDisplay: "00s",

        totalTimeForDisplay: "unknown",

        totalTime: moment.utc(600000),

        endTimeForDisplay:   "unknown",
        startTimeForDisplay: timeFormatter.format(moment.unix(scheduledTime / 1000))
      });
    });

    it("should return job duration strategy when job is uploading artifacts", () => {
      const job = TestData.stageInstanceJSON().jobs[0];
      const currentTime = new Date();
      const scheduledTime = currentTime.getTime() - (1000 * 60 * 10); // 10 mins ago
      const assignedTime = currentTime.getTime() - (1000 * 60 * 8); // 8 mins ago
      const preparingTime = currentTime.getTime() - (1000 * 60 * 7); // 7 mins ago
      const buildingTime = currentTime.getTime() - (1000 * 60 * 5); // 7 mins ago
      const uploadingArtifactsTime = currentTime.getTime() - (1000 * 60 * 2); // 7 mins ago

      job.result = Result[Result.Passed]; // the server sets it when the upload starts
      job.job_state_transitions = [
        {
          state:             "Scheduled",
          state_change_time: scheduledTime
        },
        {
          state:             "Assigned",
          state_change_time: assignedTime
        },
        {
          state:             "Preparing",
          state_change_time: preparingTime
        },
        {
          state:             "Building",
          state_change_time: buildingTime
        },
        {
          state:             "Completing",
          state_change_time: uploadingArtifactsTime
        }
      ];

      expect(JobDurationStrategyHelper.getDuration(job, undefined)).toEqual({
        isJobInProgress:                 true,
        waitTimePercentage:              30,
        preparingTimePercentage:         20,
        buildTimePercentage:             30,
        uploadingArtifactTimePercentage: 20,
        unknownTimePercentage:           0,

        waitTimeForDisplay:              "03m 00s",
        preparingTimeForDisplay:         "02m 00s",
        buildTimeForDisplay:             "03m 00s",
        uploadingArtifactTimeForDisplay: "02m 00s",

        totalTimeForDisplay: "unknown",

        totalTime: moment.utc(600000),

        endTimeForDisplay:   "unknown",
        startTimeForDisplay: timeFormatter.format(moment.unix(scheduledTime / 1000))
      });
    });

    it("should return job duration strategy when job is completed", () => {
      const job = TestData.stageInstanceJSON().jobs[0];
      const currentTime = new Date();
      const scheduledTime = currentTime.getTime() - (1000 * 60 * 10); // 10 mins ago
      const assignedTime = currentTime.getTime() - (1000 * 60 * 8); // 8 mins ago
      const preparingTime = currentTime.getTime() - (1000 * 60 * 7); // 7 mins ago
      const buildingTime = currentTime.getTime() - (1000 * 60 * 5); // 7 mins ago
      const uploadingArtifactsTime = currentTime.getTime() - (1000 * 60 * 2); // 7 mins ago

      job.result = Result[Result.Passed];
      job.job_state_transitions = [
        {
          state:             "Scheduled",
          state_change_time: scheduledTime
        },
        {
          state:             "Assigned",
          state_change_time: assignedTime
        },
        {
          state:             "Preparing",
          state_change_time: preparingTime
        },
        {
          state:             "Building",
          state_change_time: buildingTime
        },
        {
          state:             "Completing",
          state_change_time: uploadingArtifactsTime
        },
        {
          state:             "Completed",
          state_change_time: currentTime.getTime()
        }
      ];

      expect(JobDurationStrategyHelper.getDuration(job, undefined)).toEqual({
        isJobInProgress:                 false,
        waitTimePercentage:              30,
        preparingTimePercentage:         20,
        buildTimePercentage:             30,
        uploadingArtifactTimePercentage: 20,
        unknownTimePercentage:           0,

        waitTimeForDisplay:              "03m 00s",
        preparingTimeForDisplay:         "02m 00s",
        buildTimeForDisplay:             "03m 00s",
        uploadingArtifactTimeForDisplay: "02m 00s",

        totalTimeForDisplay: "10m 00s",

        totalTime: moment.utc(600000),

        endTimeForDisplay:   timeFormatter.format(moment.unix(currentTime.getTime() / 1000)),
        startTimeForDisplay: timeFormatter.format(moment.unix(scheduledTime / 1000))
      });
    });
  });

  describe("With Last Passed Stage Instance", () => {
    beforeEach(() => {
      // must mock time because we internally ask moment() for the current date
      // and tests running on virtualized infra can otherwise introduce flakiness
      // of a millisecond or so, leading to random failures
      set("2015-10-15T04:29:00.000Z"); // Back to the Future 2, because, hey, why not?
    });

    afterEach(() => {
      reset();
    });

    it("should return job duration strategy when job is scheduled", () => {
      const job = TestData.stageInstanceJSON().jobs[0];
      const currentTime = new Date();
      const scheduledTime = currentTime.getTime() - (1000 * 60 * 5);

      job.result = Result[Result.Unknown];
      job.job_state_transitions = [
        {
          state:             "Scheduled",
          state_change_time: scheduledTime // scheduled 5 minute ago
        }
      ];

      expect(JobDurationStrategyHelper.getDuration(job, StageInstance.fromJSON(TestData.stageInstanceJSON()))).toEqual({
        isJobInProgress:                 true,
        waitTimePercentage:              43,
        preparingTimePercentage:         0,
        buildTimePercentage:             0,
        uploadingArtifactTimePercentage: 0,
        unknownTimePercentage:           0,

        waitTimeForDisplay:              "05m 00s",
        preparingTimeForDisplay:         "00s",
        buildTimeForDisplay:             "00s",
        uploadingArtifactTimeForDisplay: "00s",

        totalTimeForDisplay: "unknown",

        totalTime: moment.utc(12 * 60 * 1000), // already waited 2 minutes longer than last time

        endTimeForDisplay:   "unknown",
        startTimeForDisplay: timeFormatter.format(moment.unix(scheduledTime / 1000))
      });
    });

    // the last passed job waited 3 minutes, prepared for 2, built for 3 and uploaded for 2
    it("should expect the total time of the last passed job while no step is over its time", () => {
      expect(estimatedMinutes([["Scheduled", 1]])).toBe(10);
    });

    it("should use the actual wait time once the job is preparing", () => {
      expect(estimatedMinutes([["Scheduled", 1], ["Assigned", 0], ["Preparing", 0]])).toBe(1 + 2 + 3 + 2);
    });

    it("should use the actual time of finished steps that took longer than last time", () => {
      expect(estimatedMinutes([["Scheduled", 6], ["Preparing", 5], ["Building", 1]])).toBe(6 + 5 + 3 + 2);
    });

    it("should extend the total time when the current step takes longer than last time", () => {
      expect(estimatedMinutes([["Scheduled", 3], ["Preparing", 2], ["Building", 8]])).toBe(3 + 2 + 8 + 2);
      expect(estimatedMinutes([["Scheduled", 3], ["Preparing", 2], ["Building", 3], ["Completing", 7]])).toBe(3 + 2 + 3 + 7);
    });

    it("should use the actual time of a completed job", () => {
      expect(estimatedMinutes([["Scheduled", 1], ["Preparing", 1], ["Building", 1], ["Completing", 1], ["Completed", 0]])).toBe(4);
    });

    // takes the states the job has reached, each with the minutes spent in it so far
    function estimatedMinutes(states: Array<[JobState, number]>): number {
      const job = TestData.stageInstanceJSON().jobs[0];
      let time = Date.now() - states.reduce((sum, [, minutes]) => sum + minutes, 0) * 60 * 1000;

      job.job_state_transitions = states.map(([state, minutes]) => {
        const transition = {state, state_change_time: time};
        time += minutes * 60 * 1000;
        return transition;
      });
      // the server sets the result when the job starts uploading artifacts
      job.result = Result[states.some(([state]) => state === "Completing") ? Result.Passed : Result.Unknown];

      const lastPassedStage = StageInstance.fromJSON(TestData.stageInstanceJSON());
      return JobDurationStrategyHelper.getDuration(job, lastPassedStage).totalTime.valueOf() / (60 * 1000);
    }
  });
});
