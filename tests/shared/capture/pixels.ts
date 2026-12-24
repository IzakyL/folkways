import { readFileSync } from "node:fs";
import path from "node:path";
import { media } from "@izakyl/blockwright-minecraft";
import { REPO_ROOT } from "../harness/out-paths";

/** A screenshot decoded, with the GUI scale it was taken at, so boxes can be given in GUI pixels. */
export type Picture = { width: number; height: number; rgba: Uint8Array | Buffer; scale: number };

/** A box in GUI pixels, as the layout and the panels report them. */
export type Box = { left: number; top: number; right: number; bottom: number };

export const box = (x: number, y: number, width: number, height: number): Box =>
  ({ left: x, top: y, right: x + width, bottom: y + height });

/** Reads a take by its path relative to the repository (a VisualRun entry's path). */
export function picture(rel: string, scale: number): Picture {
  const png = media.decodePng(readFileSync(path.join(REPO_ROOT, rel)));
  return { width: png.width, height: png.height, rgba: png.rgba, scale };
}

function* pixels(picture: Picture, area: Box) {
  const left = Math.max(0, Math.floor(area.left * picture.scale));
  const top = Math.max(0, Math.floor(area.top * picture.scale));
  const right = Math.min(picture.width, Math.ceil(area.right * picture.scale));
  const bottom = Math.min(picture.height, Math.ceil(area.bottom * picture.scale));
  for (let y = top; y < bottom; y++) {
    for (let x = left; x < right; x++) {
      const at = (y * picture.width + x) * 4;
      yield [picture.rgba[at], picture.rgba[at + 1], picture.rgba[at + 2]] as const;
    }
  }
}

const lightness = ([r, g, b]: readonly [number, number, number]) => 0.2126 * r + 0.7152 * g + 0.0722 * b;

/** The mean lightness of the box, 0 to 255. */
export function brightness(picture: Picture, area: Box) {
  let sum = 0;
  let count = 0;
  for (const pixel of pixels(picture, area)) {
    sum += lightness(pixel);
    count++;
  }
  return count ? sum / count : 0;
}

/** How much the box varies, the standard deviation of its lightness: text and icons drawn on a plate vary. */
export function detail(picture: Picture, area: Box) {
  const values = [...pixels(picture, area)].map(lightness);
  if (values.length === 0) return 0;
  const mean = values.reduce((sum, value) => sum + value, 0) / values.length;
  return Math.sqrt(values.reduce((sum, value) => sum + (value - mean) ** 2, 0) / values.length);
}

/** The share of the box whose pixels pass the test. */
export function share(picture: Picture, area: Box, test: (r: number, g: number, b: number) => boolean) {
  let hit = 0;
  let count = 0;
  for (const [r, g, b] of pixels(picture, area)) {
    if (test(r, g, b)) hit++;
    count++;
  }
  return count ? hit / count : 0;
}

/** The share of the box that differs between two pictures of the same size by more than `threshold` in RGB. */
export function changed(before: Picture, after: Picture, area: Box, threshold = 60) {
  if (before.width !== after.width || before.height !== after.height) {
    throw new Error(`pictures differ in size: ${before.width}x${before.height} and ${after.width}x${after.height}`);
  }
  const a = [...pixels(before, area)];
  const b = [...pixels(after, area)];
  let moved = 0;
  for (let i = 0; i < a.length; i++) {
    if (Math.abs(a[i][0] - b[i][0]) + Math.abs(a[i][1] - b[i][1]) + Math.abs(a[i][2] - b[i][2]) > threshold) moved++;
  }
  return a.length ? moved / a.length : 0;
}

/** Reddish pixels: a refusal's tint. */
export const reddish = (r: number, g: number, b: number) => r > 120 && r > g * 1.6 && r > b * 1.6;
