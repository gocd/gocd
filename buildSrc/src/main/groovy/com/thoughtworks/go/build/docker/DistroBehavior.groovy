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

package com.thoughtworks.go.build.docker

import com.thoughtworks.go.build.AdoptiumVersion
import com.thoughtworks.go.build.Architecture
import com.thoughtworks.go.build.OperatingSystem

trait DistroBehavior {

  List<DistroVersion> getSupportedVersions() {
    return []
  }

  abstract String name()

  String getBaseImageLocation(DistroVersion distroVersion) {
    "docker.io/${name()}:${distroVersion.releaseName}"
  }

  DistroVersion getVersion(String version) {
    return (supportedVersions.find { supportedVersion ->
      supportedVersion.version == version
    }) ?: { throw new RuntimeException("Version [${version}] is not defined for this distro.") }()
  }

  List<String> getBaseImageUpdateCommands(DistroVersion v) {
    throw new RuntimeException("Subclasses must implement!")
  }

  List<String> getCreateUserAndGroupCommands() {
    return [
      'useradd -l -u ${UID} -g root -d /home/go -m go'
    ]
  }

  String getMultiStageInputImage() {
    null
  }

  String getMultiStageInputDirectory() {
    null
  }

  List<String> getInstallPrerequisitesCommands(DistroVersion v) {
    throw new RuntimeException("Subclasses must implement!")
  }

  List<String> getInstallJavaCommands(AdoptiumVersion version) {
    def downloadUrl = version.toDownloadURLFor(operatingSystemVariant, Architecture.dockerDynamic)

    return [
      "curl --fail --location --silent --show-error \"${downloadUrl}\" --output /tmp/jre.tar.gz",
      'mkdir -p /gocd-jre',
      'tar -xf /tmp/jre.tar.gz -C /gocd-jre --strip 1',
      'rm -rf /tmp/jre.tar.gz',
      // GoCD runs with compact object headers & compressed oops (heaps < 32GB) so only needs classes_coh.jsa CDS archive
      'rm -f /gocd-jre/lib/server/classes.jsa /gocd-jre/lib/server/classes_nocoops*.jsa',
    ]
  }

  OperatingSystem getOperatingSystemVariant() {
    OperatingSystem.linux
  }

  Set<Architecture> getSupportedArchitectures() {
    [Architecture.x64, Architecture.aarch64]
  }

  Architecture getDockerVerifyArchitecture() {
    Architecture.current() in supportedArchitectures ? Architecture.current(): supportedArchitectures.first()
  }

  Map<String, String> getEnvironmentVariables(DistroVersion distroVersion) {
    return [GO_JAVA_HOME: '/gocd-jre']
  }

  boolean isPrivilegedModeSupport() {
    return false
  }

  boolean isContinuousRelease() {
    return false
  }

  List<List<String>> getAdditionalVerifyCommands() {
    []
  }

}
