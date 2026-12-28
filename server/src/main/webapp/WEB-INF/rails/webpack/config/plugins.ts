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

import ESLintPlugin from "eslint-webpack-plugin";
import ForkTsCheckerWebpackPlugin from "fork-ts-checker-webpack-plugin";
import HtmlWebpackPlugin from "html-webpack-plugin";
import _ from "lodash";
import MiniCssExtractPlugin from "mini-css-extract-plugin";
import fs from "node:fs";
import {createRequire} from "node:module";
import path from "node:path";
import StylelintPlugin from "stylelint-webpack-plugin";
import webpack, {type Compiler, type WebpackPluginInstance} from "webpack";
import {WebpackAssetsManifest} from "webpack-assets-manifest";
import {type ConfigOptions, getEntries} from "./variables.ts";
import {LicensePlugins} from "./webpack-license-plugin.ts";

const jasmineCore = createRequire(import.meta.url)("jasmine-core");

export function plugins(configOptions: ConfigOptions): WebpackPluginInstance[] {
  const plugins: WebpackPluginInstance[] = [
    new ESLintPlugin({
      extensions: ["js", "msx", "ts", "tsx"],
      exclude: ["node_modules", "webpack/gen"],
      failOnWarning: !configOptions.watch,
      failOnError: !configOptions.watch,
      cache: true,
      cacheLocation: path.join(configOptions.cacheDir, "eslint-webpack-plugin"),
    }),
    new StylelintPlugin({
      configFile: path.join(configOptions.railsRoot, ".stylelintrc.yml"),
      files: configOptions.assetsDir,
      failOnWarning: true,
      cache: true,
      cacheLocation: path.join(configOptions.cacheDir, "stylelint-webpack-plugin"),
    }),
    new WebpackAssetsManifest({
      output: "manifest.json",
      entrypoints: true,
      writeToDisk: true,
      publicPath: true,
    }),
    new webpack.ProvidePlugin(
      {
        "$": "jquery",
        "jQuery": "jquery",
        "window.jQuery": "jquery"
      }),
    new LicensePlugins(configOptions.licenseReportFile),
    new ForkTsCheckerWebpackPlugin({
      typescript: {memoryLimit: 800, diagnosticOptions: {semantic: true, syntactic: true}}
    })
  ];

  if (configOptions.production) {
    plugins.push(new MiniCssExtractPlugin(
      {
        filename: "[name]-[contenthash].css",
        chunkFilename: "[id]-[contenthash].css",
        ignoreOrder: true
      }));
  } else {
    const jasmineFiles = jasmineCore.files;

    const entries = getEntries(configOptions);

    const jasmineIndexPage = {
      inject: true,
      xhtml: true,
      filename: "_specRunner.html",
      template: path.join(configOptions.railsRoot, "spec", "webpack", "_specRunner.html.ejs"),
      jasmineJsFiles: _.map(jasmineFiles.jsFiles.concat(jasmineFiles.bootFiles), (file) => {
        return `__jasmine/${file}`;
      }),
      jasmineCssFiles: _.map(jasmineFiles.cssFiles, (file) => {
        return `__jasmine/${file}`;
      }),
      excludeChunks: _.keys(entries)
    };

    class JasmineAssetsPlugin {
      apply(compiler: Compiler) {
        compiler.hooks.emit.tapAsync(
          "JasmineAssetsPlugin",
          (compilation, callback) => {
            const allJasmineAssets = jasmineFiles.jsFiles
              .concat(jasmineFiles.bootFiles)
              .concat(jasmineFiles.cssFiles);

            _.each(allJasmineAssets, (asset) => {
              const contents = fs.readFileSync(path.join(jasmineFiles.path, asset));
              compilation.emitAsset(`__jasmine/${asset}`, new webpack.sources.RawSource(contents));
            });

            callback();
          });
      }
    }

    plugins.push(new HtmlWebpackPlugin(jasmineIndexPage));
    plugins.push(new JasmineAssetsPlugin());
  }
  return plugins;
}
