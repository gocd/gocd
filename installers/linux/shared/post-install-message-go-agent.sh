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

echo "Installation of GoCD Agent completed."
echo "--> Please edit /usr/share/@name@/wrapper-config/wrapper-properties.conf and set the server to the url address of your GoCD Server (https://example.com:8153/go)."
echo "--> To ensure full end-to-end transport security between the agent and server"
echo "--> see https://docs.gocd.org/current/installation/ssl_tls/end_to_end_transport_security.html"
echo "--> Once that is done start the GoCD Agent with '/usr/share/@name@/bin/@name@ start', or via your native service manager as detected below."
echo "    '/usr/share/@name@/bin/@name@ status' = $(/usr/share/@name@/bin/@name@ status)"
