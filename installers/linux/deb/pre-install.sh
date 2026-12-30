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

# See https://www.debian.org/doc/debian-policy/ch-maintainerscripts.html for the arguments
before_install() {
  #include shared/create-user.sh
}

before_upgrade() {
  # Check if the service is running, and stop it before upgrading
  rm -rf /var/run/@name@-running-check-from-deb-package
  if invoke-rc.d @name@ status > /dev/null 2>&1; then
    mkdir -p /var/run/@name@-running-check-from-deb-package
    touch /var/run/@name@-running-check-from-deb-package/running
    invoke-rc.d @name@ stop || true
  fi
}

case "$1" in
  install|upgrade)
    # There is a previous version when upgrading, or when only its config files remain
    if [ -z "$2" ]; then before_install; else before_upgrade; fi
    ;;
esac
