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

import {Configuration} from "models/shared/configuration";

describe("Configuration", () => {
  it("should mask secure properties with an encrypted value", () => {
    const configuration = Configuration.fromJSON({key: "password", secure: true, encrypted_value: "AES:foo"});

    expect(configuration.isEncrypted()).toBe(true);
    expect(configuration.displayValue()).toMatch(/^\*+$/);
    expect(configuration.toJSON()).toEqual({key: "password", encrypted_value: "AES:foo"});
  });

  it("should mask secure properties whose encrypted value is hidden from the user", () => {
    const configuration = Configuration.fromJSON({key: "password", secure: true});

    expect(configuration.isEncrypted()).toBe(true);
    expect(configuration.displayValue()).toMatch(/^\*+$/);
    expect(configuration.toJSON()).toEqual({key: "password", value: ""});
  });

  it("should not mask other properties", () => {
    const configuration = Configuration.fromJSON({key: "user", value: "bob"});

    expect(configuration.isEncrypted()).toBe(false);
    expect(configuration.displayValue()).toBe("bob");
    expect(configuration.toJSON()).toEqual({key: "user", value: "bob"});
  });
});
