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
after_install() {
  # initialize init script symlinks on first install
  /usr/share/@name@/bin/@name@ install 2>&1

  #include shared/set-jre-location.sh

  #include shared/post-install-message-@name@.sh
}

after_upgrade() {
  if [ "@name@" = "go-agent" ]; then
    # Ensure the bootstrapper starts with its bundled launcher, rather than the previous version's, in case the
    # bootstrapper-to-launcher contract or required Java version changed.
    rm -f /var/lib/go-agent/agent-launcher.jar
  fi

  /usr/share/@name@/bin/@name@ install 2>&1 || true

  if [ -e /var/run/@name@-running-check-from-deb-package ]; then
    rm -rf /var/run/@name@-running-check-from-deb-package
    /usr/share/@name@/bin/@name@ start
  fi
}

case "$1" in
  configure)
    # There is a previous version when upgrading, or when only its config files remained
    if [ -z "$2" ]; then after_install; else after_upgrade; fi
    ;;
  abort-remove)
    after_install
    ;;
esac
