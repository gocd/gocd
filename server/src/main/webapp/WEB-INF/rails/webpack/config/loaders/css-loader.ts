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

import type {ConfigOptions} from "../variables.ts";
import MiniCssExtractPlugin from "mini-css-extract-plugin";
import path from "node:path";
import webpack from "webpack";

export function getCssLoaders(configOptions: ConfigOptions): webpack.RuleSetRule {
  return {
    test: /\.(s)?css$/,
    exclude: /node_modules/,
    use: [
      {
        loader: configOptions.production ? MiniCssExtractPlugin.loader : "style-loader",
        options: {
          esModule: false // we need CommonJS modules
        }
      },
      {
        loader: path.resolve(import.meta.dirname, "type-declarations-for-css-modules.ts"),
      },
      {
        loader: "css-loader",
        options: {
          esModule: false,
          modules: {
            mode: "local",
            localIdentName: "[name]__[local]___[hash:base64:5]",
            exportLocalsConvention: "camel-case",
            exportOnlyLocals: false
          },
          sourceMap: true,
          importLoaders: 1
        }
      },
      {
        loader: "sass-loader", // compiles Sass to CSS, defaults to Dart Sass
        options: {
          sourceMap: true,
          sassOptions: { // Also see rails/config/application.rb for similar config for Sprockets
            quietDeps: false, // Want to know if dependencies will break with future Dart Sass versions
            silenceDeprecations: [ // Dart Sass 3.0 removals; mainly within FontAwesome, Foundation Sites and Bourbon
              'import',
              'global-builtin',
              'if-function',
              'color-module-compat',
            ],
          }
        }
      }
    ]
  };
}
