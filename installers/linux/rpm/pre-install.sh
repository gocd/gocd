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

before_install() {
  #include shared/create-user.sh
}

before_upgrade() {
  # Check if the service is running, and stop it before upgrading
  rm -rf /var/lib/rpm-state/@name@
  if /usr/share/@name@/bin/@name@ status > /dev/null 2>&1; then
    mkdir -p /var/lib/rpm-state/@name@
    touch /var/lib/rpm-state/@name@/running
    /usr/share/@name@/bin/@name@ stop || true
  fi
}

# The argument is the number of versions which will be installed afterwards
if [ "$1" -eq 1 ]; then before_install; else before_upgrade; fi
