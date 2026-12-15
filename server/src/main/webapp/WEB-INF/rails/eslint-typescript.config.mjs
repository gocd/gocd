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
import importX from "eslint-plugin-import-x";
import tseslint from "typescript-eslint";
import {mithrilJsxParserOptions, mithrilJsxRuleOverrides} from "./eslint-webpacked.config.mjs";

export const typescriptConfig = {
  files: ["webpack/**/*.{ts,tsx}", "spec/webpack/**/*.{ts,tsx}"],

  extends: [js.configs.recommended, tseslint.configs.recommended, eslintReact.configs["recommended-typescript"]],

  plugins: {
    "@stylistic": stylistic,
    "import-x": importX,
  },

  languageOptions: {
    parserOptions: {
      ...mithrilJsxParserOptions,
      projectService: true, // Type information, for type-aware rules
      tsconfigRootDir: import.meta.dirname,
    },
  },

  rules: {
    ...mithrilJsxRuleOverrides,

    // Equivalents of tslint:recommended rules which the presets above do not cover
    "@typescript-eslint/adjacent-overload-signatures": "error",
    "@typescript-eslint/consistent-type-assertions": ["error", {assertionStyle: "as"}],
    "@typescript-eslint/no-empty-function": "error", // tslint's no-empty also covered empty functions
    // Like tslint's no-empty-interface, except empty interfaces extending a single type, used for typing mixins
    "@typescript-eslint/no-empty-object-type": ["error", {allowObjectTypes: "always", allowInterfaces: "with-single-extends"}],
    "@typescript-eslint/prefer-for-of": "error",
    "@typescript-eslint/prefer-function-type": "error",
    "@typescript-eslint/unified-signatures": "error",
    "@typescript-eslint/unbound-method": ["error", {ignoreStatic: true}], // Methods passed as callbacks lose `this`
    "dot-notation": "error",
    "eqeqeq": ["error", "always", {null: "ignore"}],
    "guard-for-in": "error",
    "no-bitwise": "error",
    "no-caller": "error",
    "no-cond-assign": ["error", "always"],
    "no-console": "error",
    "no-eval": "error",
    "no-labels": ["error", {allowLoop: true, allowSwitch: true}],
    "no-new-wrappers": "error",
    "no-throw-literal": "error",
    "no-undef-init": "error",
    "no-var": "error",
    "object-shorthand": "error",
    "prefer-arrow-callback": ["error", {allowNamedFunctions: true}],
    "prefer-const": "error",
    "radix": "error",

    // Previously customised in tslint.json
    "@typescript-eslint/array-type": ["error", {default: "array-simple"}],
    "@typescript-eslint/naming-convention": ["error",
      {selector: "interface", format: null, custom: {regex: "^I[A-Z]", match: false}},
      {selector: "class", format: ["PascalCase"]},
    ],
    "@typescript-eslint/member-ordering": ["error", {
      default: [
        "public-static-field",
        "private-static-field",

        "public-instance-field",
        "private-instance-field",

        "public-constructor",
        "private-constructor",

        "public-static-method",
        "public-instance-method",
        "protected-instance-method",

        "private-static-method",
        "private-instance-method",
      ],
    }],
    "import-x/order": ["error", {
      groups: [["builtin", "external", "internal", "unknown", "type"], ["parent", "sibling", "index"], "object"], // object = TS import aliases
      "newlines-between": "ignore",
      alphabetize: {order: "asc", caseInsensitive: true},
      named: {enabled: true, types: "mixed"},
    }],

    // formatting, previously in tslint.json
    "@stylistic/new-parens": "error",
    "@stylistic/no-multiple-empty-lines": ["error", {max: 1}],
    "@stylistic/no-trailing-spaces": "error",
    // tslint's object-literal-key-quotes has no equivalent: @stylistic/quote-props also applies to interface/type members
    "@stylistic/semi": ["error", "always"],
    "@stylistic/type-annotation-spacing": "error", // defaults match tslint's typedef-whitespace "nospace" before colons

    // typescript-eslint recommended rules which tslint did not enforce here
    "@typescript-eslint/ban-ts-comment": "off",
    "@typescript-eslint/no-explicit-any": "off",
    "@typescript-eslint/no-namespace": "off",
    "@typescript-eslint/no-require-imports": "off",             // TODO: convert remaining require() calls, then remove
    "@typescript-eslint/no-this-alias": "off",
    "@typescript-eslint/no-unsafe-declaration-merging": "off",  // used deliberately for typing mixins (see applyMixins)
    "@typescript-eslint/no-unused-expressions": ["error", {allowShortCircuit: true, allowTernary: true}],
    "@typescript-eslint/no-unused-vars": "off",                 // covered by TypeScript's noUnusedLocals

    // eslint:recommended rules which tslint did not enforce here. TODO: fix the remaining violations, then remove
    "no-case-declarations": "off",
    "no-useless-escape": "off",
  },
};

// Specs commonly pass methods around without calling them, e.g. `expect(obj.method).toHaveBeenCalled()`
export const typescriptSpecConfig = {
  files: ["**/*_spec.{ts,tsx}"],
  rules: {
    "@typescript-eslint/unbound-method": "off",
  },
};
