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

import _ from "lodash";

/** @returns true if `str` is null, undefined or contains only whitespace */
export function isBlank(str: unknown): boolean {
  // Avoids allocating a trimmed copy; stops at the first non-whitespace character
  return str == null || !/\S/.test(String(str));
}

export function defaultToIfBlank<T, D>(value: T, defaultValue: D): T | D {
  return isBlank(value) ? defaultValue : value;
}

/**
 * Converts free text into a lower-case, hyphenated slug with diacritics removed, suitable for ids and data-test-ids,
 * e.g. `Café: Déjà_vu!` => `cafe-deja-vu`. Unlike `_.kebabCase()`, does not split words on digits or capital letters,
 * e.g. `build2Deploy` => `build2deploy`.
 */
export function slugify(str: string): string {
  return _.trim(_.deburr(str).replace(/[^\w\s-]/g, "-").toLowerCase().trim().replace(/[-_\s]+/g, "-"), "-");
}

/** Converts an identifier into a human readable label, dropping any id suffix, e.g. `pipelineName` or `pipeline_name_id` => `Pipeline name` */
export function humanize(identifier: string): string {
  return _.upperFirst(_.lowerCase(identifier).replace(/ id$/, ""));
}

export function snakeCaser(_key: string, value: any) {
  if (value && typeof value === "object" && !_.isArray(value)) {
    const replacement: { [key: string]: any } = {};
    for (const k in value) {
      if (!k.startsWith("__")) {
        if (Object.hasOwnProperty.call(value, k)) {
          replacement[_.snakeCase(k)] = value[k];
        }
      }
    }
    return replacement;
  }
  return value;
}

export function camelCaser(_key: string, value: any): any {
  if (value && typeof value === "object" && !_.isArray(value)) {
    const replacement: { [key: string]: any } = {};
    for (const k in value) {
      if (Object.hasOwnProperty.call(value, k)) {
        replacement[_.camelCase(k)] = value[k];
      }
    }
    return replacement;
  }
  return value;
}

export function caseInsensitiveCompare(a: string, b: string) {
  a = a.toLocaleLowerCase();
  b = b.toLocaleLowerCase();

  return (a < b) ? -1 : (a > b) ? 1 : 0;
}
