#!/bin/sh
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

after_install() {
  # initialize init script symlinks on first install
  /usr/share/@name@/bin/@name@ install 2>&1
}

after_upgrade() {
  if [ "@name@" = "go-agent" ]; then
    # Ensure the bootstrapper starts with its bundled launcher, rather than the previous version's, in case the
    # bootstrapper-to-launcher contract or required Java version changed.
    rm -f /var/lib/go-agent/agent-launcher.jar
  fi

  /usr/share/@name@/bin/@name@ install 2>&1 || true

  if [ -e /var/lib/rpm-state/@name@/running ]; then
    rm -rf /var/lib/rpm-state/@name@/running
    /usr/share/@name@/bin/@name@ start
  fi
}

# The argument is the number of versions which will be installed afterwards
if [ "$1" -eq 1 ]; then after_install; else after_upgrade; fi
