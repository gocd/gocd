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

// Runs within HTML artifacts, before their own scripts. See IsolatedArtifactHtmlPage.

// Browsers do not allow isolated pages to use storage or cookies, and many reports fail to display if trying to do so
// throws an error. Gives them storage which lasts until the page is closed.
(function () {
  class TemporaryStorage {
    get length() {
      return Object.keys(this).length;
    }

    key(index) {
      return Object.keys(this)[index] ?? null;
    }

    getItem(key) {
      return Object.hasOwn(this, key) ? this[key] : null;
    }

    setItem(key, value) {
      this[key] = String(value);
    }

    removeItem(key) {
      delete this[key];
    }

    clear() {
      Object.keys(this).forEach((key) => delete this[key]);
    }
  }

  function replaceIfBlocked(owner, property, value) {
    try {
      owner[property];
    } catch {
      Object.defineProperty(owner, property, {value, writable: true});
    }
  }

  replaceIfBlocked(window, "localStorage", new TemporaryStorage());
  replaceIfBlocked(window, "sessionStorage", new TemporaryStorage());
  replaceIfBlocked(document, "cookie", "");

  document.currentScript.remove();
})();

// GoCD cannot see the height of isolated pages within job tabs, so tell it. Does nothing elsewhere, including in frames
// within the page itself, as only the frame created by _customized.ftlh has this name.
(function () {
  if (window.name !== "isolated-artifact-tab") {
    return;
  }

  let lastWidth = window.innerWidth;
  let onlyFrameHeightChanged = false;

  // Pages sized relative to the frame's height would otherwise make it grow forever
  window.addEventListener("resize", () => {
    onlyFrameHeightChanged = window.innerWidth === lastWidth;
    lastWidth = window.innerWidth;
    setTimeout(() => onlyFrameHeightChanged = false);
  });

  const observer = new ResizeObserver(() => {
    if (!onlyFrameHeightChanged) {
      const page = document.documentElement;
      // Content can overflow the page's own height, such as with `html { height: 100% }`
      const height = page.scrollHeight > window.innerHeight ? page.scrollHeight : Math.ceil(page.getBoundingClientRect().height);
      window.parent.postMessage({isolatedPageHeight: height}, window.location.origin);
    }
  });
  observer.observe(document.documentElement);
  window.addEventListener("load", () => observer.observe(document.body));
})();
