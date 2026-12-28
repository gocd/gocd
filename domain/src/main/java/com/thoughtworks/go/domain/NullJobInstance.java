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
package com.thoughtworks.go.domain;

import com.thoughtworks.go.util.TimeProvider;
import org.jetbrains.annotations.NotNull;

import java.util.Calendar;
import java.util.Date;

public class NullJobInstance extends JobInstance {
    public static final JobInstance NAMELESS = new NullJobInstance("");
    private static final Date NEVER = never();

    private static @NotNull Date never() {
        Calendar calendar = Calendar.getInstance();
        calendar.set(1900, Calendar.JANUARY, 1, 0, 0, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTime();
    }

    public NullJobInstance(String name) {
        super(name, new TimeProvider());
    }

    @Override
    public long getId() {
        return 0;
    }

    @Override
    public JobState getState() {
        return JobState.Unknown;
    }

    @Override
    public JobResult getResult() {
        return JobResult.Unknown;
    }

    @Override
    public boolean isNull() {
        return true;
    }

    @Override
    public Date getStartedDateFor(JobState jobState) {
        return NEVER;
    }

    @Override
    public JobState currentStatus() {
        return JobState.Waiting;
    }

    @Override
    public String displayStatusWithResult() {
        return getState().toLowerCase();
    }

    @Override
    public @NotNull JobInstance mostRecentPassed(@NotNull JobInstance champion) {
        return champion;
    }

    @Override
    public String buildLocatorUrlSafe() {
        return "NULLJOB";
    }

    @Override
    public String buildLocatorForDisplay() {
        return buildLocatorUrlSafe();
    }
}
