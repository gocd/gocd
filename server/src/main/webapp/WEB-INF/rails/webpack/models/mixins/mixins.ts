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
/**
 * Copies the methods and accessors of each mixin class (including those it inherits) onto `target.prototype`,
 * for classes that cannot extend the mixin. `constructor` is never copied, and members defined by `target` itself
 * take precedence, as they would with inheritance.
 *
 * Instance state (fields, closures) is not copied; initialize it from the target's constructor via the mixin's
 * `mixInto()`. Declare `interface Target extends Mixin {}` alongside the class for typing.
 */
export function applyMixins(target: Function, ...mixins: Function[]) { // eslint-disable-line @typescript-eslint/no-unsafe-function-type
  for (const mixin of mixins) {
    for (let proto = mixin.prototype; proto && proto !== Object.prototype; proto = Object.getPrototypeOf(proto)) {
      for (const name of Object.getOwnPropertyNames(proto)) {
        // Walks from the mixin towards its ancestors, so the first definition found is the most specific. Anything
        // already present (defined by target, or copied from a more specific prototype) is kept.
        if (name !== "constructor" && !Object.prototype.hasOwnProperty.call(target.prototype, name)) {
          Object.defineProperty(target.prototype, name, Object.getOwnPropertyDescriptor(proto, name)!);
        }
      }
    }
  }
}
