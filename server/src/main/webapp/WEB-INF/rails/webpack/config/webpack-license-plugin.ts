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

/* global process */

import fsExtra from "fs-extra";
import licenseChecker from "license-checker";
import _ from "lodash";
import fs from "node:fs";
import path from "node:path";
import webpack from "webpack";

function packageFor(fileName: string, packagesByDir: Map<string, string>): string | undefined {
  let dir = path.dirname(fs.realpathSync(fileName)); // packages in node-vendor are symlinked
  while (!packagesByDir.has(dir) && dir !== path.dirname(dir)) {
    if (path.basename(dir) === "node_modules") {
      throw new Error(`Unable to find license data for ${fileName}`);
    }
    dir = path.dirname(dir);
  }
  return packagesByDir.get(dir);
}

// Splits SPDX expressions such as "(MIT OR GPL-2.0)", and removes the * from licenses guessed from the license text
function licenseIdsFrom(licenses: string | string[] | undefined): string[] {
  return _.castArray(licenses ?? []).flatMap((license) => license.replace(/[()*]/g, "").split(/ (?:AND|OR) /));
}

export class LicensePlugins {
  private readonly licenseReportFile: string;

  constructor(licenseReportFile: string) {
    this.licenseReportFile = licenseReportFile;
  }

  apply(compiler: webpack.Compiler) {
    licenseChecker.init({json: true, production: false, start: process.cwd()}, this.perform(compiler));
  }

  private perform(compiler: webpack.Compiler) {
    return (err: Error, licenseData: licenseChecker.ModuleInfos) => {
      if (err) {
        console.error("Found error"); // eslint-disable-line no-console
        console.error(err); // eslint-disable-line no-console
        process.exit(1);
      }

      const packagesByDir = new Map(Object.entries(licenseData)
                                          .filter(([, {path: dir}]) => dir !== process.cwd())
                                          .map(([nameWithVersion, {path: dir}]) => [fs.realpathSync(dir!), nameWithVersion]));
      const filenames: string[] = [];
      compiler.hooks.emit.tapAsync("LicensePlugin", (compilation, callback) => {
        compilation.chunks.forEach((chunk) => {
          chunk.getModules()
               .flatMap((chunkModule: any) => chunkModule.modules ?? [chunkModule]) // production builds concatenate modules together
               .forEach((chunkModule: any) => {
                 if (chunkModule.resource) { // runtime/generated modules have no resource
                   filenames.push(chunkModule.resource);
                 }
                 if (/\.(css|scss|sass)$/.test(chunkModule.resource)) {
                   const stylesheetFiles: string[] = [...chunkModule.buildInfo.snapshot.getFileIterable()]; // includes @imported stylesheets and fonts
                   filenames.push(...stylesheetFiles.filter((file) => /\.(css|scss|sass|woff2?)$/.test(file)));
                 }
               });
        });
        callback();

        const licenseReport = _.chain(filenames)
                               .uniq()
                               .map((fileName) => packageFor(fileName, packagesByDir))
                               .compact()
                               .uniq()
                               .sort()
                               .reduce((accumulator, nameWithVersion) => {
                                 const licenseDataForModule = licenseData[nameWithVersion];
                                 const [, moduleName, moduleVersion] = nameWithVersion.match(/^(.+)@(.+)$/)!;

                                 if (licenseDataForModule.licenseFile) {
                                   const licenseReportDirForModule = path.join(path.dirname(this.licenseReportFile),
                                                                               `${moduleName}-${moduleVersion}`);
                                   fsExtra.removeSync(licenseReportDirForModule);
                                   fsExtra.mkdirsSync(licenseReportDirForModule);
                                   fsExtra.copySync(licenseDataForModule.licenseFile,
                                                    path.join(licenseReportDirForModule,
                                                              path.basename(licenseDataForModule.licenseFile)));
                                 }

                                 accumulator[nameWithVersion] = {
                                   moduleName,
                                   moduleVersion,
                                   moduleUrls: [licenseDataForModule.repository],
                                   moduleLicenses: licenseIdsFrom(licenseDataForModule.licenses).map((license) => ({
                                     moduleLicense: license,
                                     moduleLicenseUrl: `https://spdx.org/licenses/${license}.html`,
                                   }))
                                 };
                                 return accumulator;
                               }, {} as { [key: string]: any }).value();

        fs.writeFileSync(this.licenseReportFile, `${JSON.stringify(licenseReport, null, 2)}\n`);
      });
    };
  }
}
