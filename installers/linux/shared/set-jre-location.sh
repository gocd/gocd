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

java="$(@jreBinaryLocator@)"
wrapper_conf_real="/usr/share/@name@/wrapper-config/wrapper.conf"
wrapper_conf_props_user="/usr/share/@name@/wrapper-config/wrapper-properties.conf"

if [ -n "${java}" ]; then
  # If found, always override wrapper.conf with packaged managed version; regardless of whether earlier config reflected a user-managed version.
  echo "(info) Configuring @name@ via '${wrapper_conf_real}' to default to package-provided Java runtime located at '${java}', unless overridden by user."
  sed -ie "s:^\\(wrapper.java.command=\\).*:\\1${java}:" "${wrapper_conf_real}"

  # Also edit the package-managed wrapper config if it happens to exist; to avoid diff confusion
  if [ -f "${wrapper_conf_real}.rpmnew" ]; then
    sed -ie "s:^\\(wrapper.java.command=\\).*:\\1${java}:" "${wrapper_conf_real}.rpmnew"
  elif [ -f "${wrapper_conf_real}.dpkg-dist" ]; then
    sed -ie "s:^\\(wrapper.java.command=\\).*:\\1${java}:" "${wrapper_conf_real}.dpkg-dist"
  fi
else
  echo "(warning) @name@ cannot locate package-installed Java runtime (may need to install recommended dependencies?). Will check for default or user-configured Java runtime."
fi

java_user_override="$(grep -oP '^wrapper.java.command\s*=\s*\K.*' "${wrapper_conf_props_user}" | tail -n 1)"
java_package="$(grep -oP '^wrapper.java.command\s*=\s*\K.*' "${wrapper_conf_real}" | tail -n 1)"

if [ -n "${java_user_override}" ] && [ -x "$(command -v ${java_user_override})" ]; then
  echo "(warn) @name@ will use the user-overridden Java runtime located at '${java_user_override}' from ${wrapper_conf_props_user}."
elif [ -z "${java_user_override}" ] && [ -x "$(command -v ${java_package})" ]; then
  echo "(info) @name@ will use the Java runtime located at '${java_package}' as configured by package in ${wrapper_conf_real}."
else
  if [ -n "${java_user_override}" ]; then
    >&2 echo "(error) Current @name@ configuration is looking for user-configured Java runtime at '${java_user_override}' but it cannot be found."
    >&2 echo "        - Package would prefer to use the runtime at '${java_package}', if available."
  else
    >&2 echo "(error) Current @name@ configuration is looking for packaged-configured Java runtime at '${java_package}' but it cannot be found."
  fi
  >&2 echo "(error) @name@ cannot locate a Java runtime to use. Please ensure a compatible Java runtime is available by doing one of:"
  >&2 echo "        - Installing the 'recommended' package dependencies which include a compatible runtime OR"
  >&2 echo "        - Pre-configuring location of a compatible 'java' executable using 'wrapper.java.command=/path/to/bin/java' in ${wrapper_conf_props_user} OR"
  >&2 echo "        - Remove any user-override of 'wrapper.java.command' from ${wrapper_conf_props_user} to allow use of the package-implied version OR"
  >&2 echo "        - Ensuring a compatible Java runtime is available by default on the PATH"
  exit 1
fi
