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
 * How far to move a popup left so it fits within the viewport, without ever pushing it past the viewport's left edge
 * (which would crop it, since the page cannot scroll left). If the viewport is too narrow for the popup, it instead
 * overflows to the right, temporarily widening the page's scrollable area without reflowing the page.
 */
export function leftShiftToFit(rect: { left: number, right: number }, viewportWidth: number, gutter = 10): number {
  const overflowOnRight = rect.right - (viewportWidth - gutter);
  const roomOnLeft      = rect.left - gutter;
  return Math.max(0, Math.min(overflowOnRight, roomOnLeft));
}

/**
 * Places an absolutely positioned popup at `naturalLeft` within its containing block, then shifts it left only as much
 * as needed to fit within the viewport (see {@link leftShiftToFit}).
 *
 * @return how far the popup was shifted left of its natural position
 */
export function placeWithinViewport(popup: HTMLElement, naturalLeft: number): number {
  popup.style.left = `${naturalLeft}px`;
  const shift      = leftShiftToFit(popup.getBoundingClientRect(), document.documentElement.clientWidth);
  popup.style.left = `${naturalLeft - shift}px`;
  return shift;
}

/** The left offset of an element from the padding edge of a containing block, i.e. the origin for `left`. */
export function leftWithin(el: Element, containingBlock: Element): number {
  return el.getBoundingClientRect().left - containingBlock.getBoundingClientRect().left - containingBlock.clientLeft;
}
