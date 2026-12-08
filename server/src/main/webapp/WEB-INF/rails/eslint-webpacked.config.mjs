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

import eslintReact from "@eslint-react/eslint-plugin";
import js from "@eslint/js";
import stylistic from "@stylistic/eslint-plugin";
import globals from "globals";
import tseslint from "typescript-eslint";

// typescript-eslint's parser also handles plain JS/JSX. Unlike other parsers, its scope analysis tracks JSX references,
// including the Mithril `m` pragma, so core no-unused-vars and no-undef understand JSX.
export const mithrilJsxParserOptions = {
  ecmaFeatures: {jsx: true},
  jsxPragma: "m",
  jsxFragmentName: null,
};

// @eslint-react rules which assume React semantics that do not apply to Mithril
export const mithrilJsxRuleOverrides = {
  "@eslint-react/no-missing-key": "off",           // Mithril does not need keys for static arrays of children
  "@eslint-react/jsx-no-key-after-spread": "off",  // `key` is a regular attribute in Mithril
  "@eslint-react/dom-no-script-url": "off",        // TODO: replace remaining `javascript:` hrefs, then remove
};

export const webpackedConfig = {
  files: ["webpack/**/*.{js,mjs,msx}", "spec/webpack/**/*.{js,mjs,msx}"],

  extends: [js.configs.recommended, eslintReact.configs.recommended],

  plugins: {
    "@stylistic": stylistic,
  },

  languageOptions: {
    globals: {
      ...globals.browser,
      ...globals.jasmine,
      angular: true,
      module: true,
    },

    parser: tseslint.parser,
    ecmaVersion: "latest",
    sourceType: "module",
    parserOptions: mithrilJsxParserOptions,
  },

  rules: {
    ...mithrilJsxRuleOverrides,
    "no-const-assign": ["error"],
    "no-var": ["error"],
    "object-shorthand": ["error"],
    "prefer-arrow-callback": ["error"],
    "prefer-const": ["error"],
    "prefer-template": ["error"],
    "block-scoped-var": ["error"],
    eqeqeq: ["error", "always"],
    camelcase: ["error"],

    "no-unused-vars": ["error", {
      args: "all",
      vars: "all",
      argsIgnorePattern: "^_.",
    }],

    "no-empty": ["error"],
    curly: ["error"],

    // formatting
    "@stylistic/arrow-parens": ["error"],
    "@stylistic/arrow-spacing": ["error"],
    "@stylistic/template-curly-spacing": ["error", "never"],
    "@stylistic/eol-last": ["error"],
    // Like the previous indent-legacy rule, ignore JSX, where attributes are typically aligned with the element name
    "@stylistic/indent": ["error", 2, {ignoredNodes: ["JSXElement", "JSXElement > *", "JSXAttribute", "JSXIdentifier", "JSXNamespacedName",
      "JSXMemberExpression", "JSXSpreadAttribute", "JSXExpressionContainer", "JSXOpeningElement", "JSXClosingElement", "JSXFragment",
      "JSXOpeningFragment", "JSXClosingFragment", "JSXText", "JSXEmptyExpression", "JSXSpreadChild"]}],
    "@stylistic/linebreak-style": ["error", "unix"],
    "@stylistic/semi": ["error", "always"],
  },
};
