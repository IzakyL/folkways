import { mkdirSync } from "node:fs";
import path from "node:path";
import { platform } from "./platform.ts";

export const REPO_ROOT = process.cwd();
export const OUT_ROOT = "tests/out";

export type Suite = "e2e" | "sable" | "visual" | "ponder" | "pattern" | "promo" | "bench";
export type Bucket = "traces" | "shots" | "reports" | "takes" | "film" | "keep" | "playwright";

const BUCKETS: Record<Suite, Bucket[]> = {
  e2e: ["traces", "shots", "reports"],
  sable: ["traces", "shots", "reports"],
  visual: ["traces", "takes"],
  ponder: ["traces", "takes"],
  pattern: ["traces", "takes"],
  promo: ["traces", "takes", "film"],
  bench: ["traces", "reports"],
};

export function outPath(suite: Suite, bucket: Bucket, ...rest: string[]): string {
  return path.posix.join(OUT_ROOT, suite, ...(suite === "e2e" ? [platform()] : []), bucket, ...rest);
}

export function outAbs(suite: Suite, bucket: Bucket, ...rest: string[]): string {
  return path.join(REPO_ROOT, outPath(suite, bucket, ...rest));
}

export function ensureOut(suite: Suite): void {
  for (const bucket of BUCKETS[suite]) {
    mkdirSync(outAbs(suite, bucket), { recursive: true });
  }
}

export function tracePath(suite: Suite, name: string): string {
  // The driver resolves relative traces from the selected manifest, which varies by platform.
  return outAbs(suite, "traces", `${name}.ndjson`);
}

export function shotPath(suite: Suite, name: string): string {
  return outPath(suite, "shots", `${name}.png`);
}

export function reportPath(suite: Suite, name: string): string {
  return outPath(suite, "reports", `${name}.json`);
}
