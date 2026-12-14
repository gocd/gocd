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

import {leftShiftToFit, leftWithin, placeWithinViewport} from "../popup_position";

describe("Popup positioning", () => {
  describe("leftShiftToFit()", () => {
    it("should not shift when it fits within the viewport", () => {
      expect(leftShiftToFit({left: 100, right: 920}, 1200)).toBe(0);
    });

    it("should shift left only as much as needed to fit within the viewport", () => {
      expect(leftShiftToFit({left: 300, right: 1120}, 1000)).toBe(130);
    });

    it("should never shift past the left edge of the viewport, overflowing to the right instead", () => {
      expect(leftShiftToFit({left: 150, right: 970}, 768)).toBe(140);
      expect(leftShiftToFit({left: 5, right: 825}, 768)).toBe(0);
    });
  });

  describe("on the page", () => {
    let container: HTMLElement;

    beforeEach(() => {
      container = document.createElement("div");
      container.setAttribute("style", "position: absolute; top: 0; left: 0; border: 3px solid; width: 100px");
      container.innerHTML = `<span style="margin-left: 40px; display: inline-block">anchor</span><div style="position: absolute; width: 200px"></div>`;
      document.body.appendChild(container);
    });

    afterEach(() => container.remove());

    it("should measure an element's offset from the padding edge of its containing block", () => {
      expect(leftWithin(container.firstElementChild!, container)).toBe(40);
    });

    it("should place a popup at its natural position when it fits", () => {
      const popup = container.lastElementChild as HTMLElement;

      expect(placeWithinViewport(popup, 25)).toBe(0);
      expect(popup.style.left).toBe("25px");
    });

    it("should shift a popup left to fit within the viewport", () => {
      const popup       = container.lastElementChild as HTMLElement;
      const naturalLeft = document.documentElement.clientWidth - 150;

      const shift = placeWithinViewport(popup, naturalLeft);

      expect(shift).toBeGreaterThan(0);
      expect(popup.style.left).toBe(`${naturalLeft - shift}px`);
      expect(popup.getBoundingClientRect().right).toBeLessThanOrEqual(document.documentElement.clientWidth - 10);
    });
  });
});
