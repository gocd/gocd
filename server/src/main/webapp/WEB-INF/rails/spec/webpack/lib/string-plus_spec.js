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
import * as s from "helpers/string-plus";

describe("caseInsensitiveCompare()", () => {
  it("allows case insensitive sorting", () => {
    expect(["B", "c", "a"].sort(s.caseInsensitiveCompare)).toEqual(["a", "B", "c"]);
  });

  it("sorts accented characters alongside their base letters", () => {
    expect(["zeta", "Éclair", "eclipse"].sort(s.caseInsensitiveCompare)).toEqual(["Éclair", "eclipse", "zeta"]);
  });

  it("sorts embedded numbers numerically", () => {
    expect(["agent-10", "Agent-2", "agent-1"].sort(s.caseInsensitiveCompare)).toEqual(["agent-1", "Agent-2", "agent-10"]);
  });
});

describe("Should sanitize JSON", () => {
  it("should change the keys of JSON to snake case", () => {
    const input = {
      toSnakeCase: "value",
      nested:      {
        toSnakeCase:   "value",
        arrays:        ["one", "two"],
        objectInArray: [{"key": "value"}, {"key2": "value2"}]
      }
    };

    /* eslint-disable camelcase */
    const expected = {
      to_snake_case: "value",
      nested:        {
        to_snake_case:   "value",
        arrays:          ["one", "two"],
        object_in_array: [{"key": "value"}, {"key_2": "value2"}]
      }
    };
    /* eslint-enable camelcase */

    expect(JSON.parse(JSON.stringify(input, s.snakeCaser))).toEqual(expected);

  });

  it('should ignore the keys that start with __', () => {
    const input = {
      toSnakeCase: "value",
      nested:      {
        __toSnakeCase: "value",
        __arrays:      ["one", "two"],
        objectInArray: [{"key": "value"}, {"key2": "value2"}]
      }
    };

    /* eslint-disable camelcase */
    const expected = {
      to_snake_case: "value",
      nested:        {
        object_in_array: [{"key": "value"}, {"key_2": "value2"}]
      }
    };
    /* eslint-enable camelcase */

    expect(JSON.parse(JSON.stringify(input, s.snakeCaser))).toEqual(expected);
  });
});

describe("isBlank()", () => {
  it("treats null, undefined and whitespace-only values as blank", () => {
    [undefined, null, "", " ", " \t\n\r 　﻿", []].forEach((v) => expect(s.isBlank(v)).withContext(JSON.stringify(v)).toBe(true));
  });

  it("treats anything else as non-blank", () => {
    ["x", "  x  ", "​", 0, false].forEach((v) => expect(s.isBlank(v)).withContext(JSON.stringify(v)).toBe(false));
  });
});

describe("defaultToIfBlank()", () => {
  it("returns the default only for blank values", () => {
    expect(s.defaultToIfBlank("  ", "default")).toBe("default");
    expect(s.defaultToIfBlank(undefined, [])).toEqual([]);
    expect(s.defaultToIfBlank("value", "default")).toBe("value");
    expect(s.defaultToIfBlank(false, true)).toBe(false);
  });
});

describe("slugify()", () => {
  it("creates lower-case hyphenated slugs", () => {
    expect(s.slugify("Pipeline Groups")).toBe("pipeline-groups");
    expect(s.slugify("  UAT-env_v1.2  ")).toBe("uat-env-v1-2");
    expect(s.slugify("Can't connect: timeout!")).toBe("can-t-connect-timeout");
    expect(s.slugify("café déjà")).toBe("cafe-deja");
  });

  it("does not split words on digits or capitals", () => {
    expect(s.slugify("build2Deploy")).toBe("build2deploy");
    expect(s.slugify("Link to login using GitHub OAuth")).toBe("link-to-login-using-github-oauth");
  });
});

describe("humanize()", () => {
  it("converts identifiers to labels", () => {
    expect(s.humanize("pipelineName")).toBe("Pipeline name");
    expect(s.humanize("pipeline_name")).toBe("Pipeline name");
    expect(s.humanize("materialUrl")).toBe("Material url");
  });

  it("drops id suffixes", () => {
    ["pluginId", "PluginID", "plugin_id"].forEach((v) => expect(s.humanize(v)).withContext(v).toBe("Plugin"));
    expect(s.humanize("id")).toBe("Id");
  });
});
