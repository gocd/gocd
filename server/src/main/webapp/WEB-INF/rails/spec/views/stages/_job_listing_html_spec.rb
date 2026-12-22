#
# Copyright Thoughtworks, Inc.
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#

require 'rails_helper'

describe "stages/_job_listing.html.erb" do
  def render_jobs(job)
    render :partial => "stages/job_listing", :locals => {:scope => {:jobs => [job], :stage_state => StageState::Passed, :has_operate_permissions => false}}
  end

  it "should escape the hostname and IP address of agents which are no longer available" do
    agent = com.thoughtworks.go.config.Agent.new("uuid", "<b>hostname</b>", "<i>ip</i>")

    render_jobs(JobInstanceModel.new(JobInstanceMother.completed("job"), JobDurationStrategy::ALWAYS_ZERO, agent))

    expect(response.body).to include("&lt;b&gt;hostname&lt;/b&gt; (&lt;i&gt;ip&lt;/i&gt;)")
    expect(response.body).not_to include("<b>hostname</b>")
  end

  it "should escape the hostname and IP address of live agents" do
    agent_instance = com.thoughtworks.go.helper.AgentInstanceMother.idleWith("uuid", "<b>hostname</b>", "<i>ip</i>", "/var/lib/go-agent", 0, "Linux", java.util.List.of, "1.0", "1.0")

    render_jobs(JobInstanceModel.new(JobInstanceMother.completed("job"), JobDurationStrategy::ALWAYS_ZERO, agent_instance))

    expect(response.body).to include('href="/go/agents/uuid">&lt;b&gt;hostname&lt;/b&gt; (&lt;i&gt;ip&lt;/i&gt;)</a>')
    expect(response.body).not_to include("<b>hostname</b>")
  end
end
