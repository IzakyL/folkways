import type { JSONReport, JSONReportSuite } from "@playwright/test/reporter";
import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { PLATFORMS } from "./platform.ts";

// Collection must be identical even when one game lacks an optional integration.
// Tests report unsupported capabilities at runtime with the reason for skipping.
test("all platforms collect the same E2E files and scenarios", () => {
  const cli = fileURLToPath(import.meta.resolve("@playwright/test/cli"));
  const output = execFileSync(process.execPath, [
    cli, "test", "--config", "tests/e2e/playwright.config.ts", "--list", "--reporter=json",
  ], { encoding: "utf8", maxBuffer: 8 * 1024 * 1024 });
  const report: JSONReport = JSON.parse(output);
  const cases = new Map<string, string[]>(PLATFORMS.map(platform => [platform, []]));

  function collect(suite: JSONReportSuite, parent: string[]) {
    const path = [...parent, suite.title];
    for (const spec of suite.specs) {
      for (const entry of spec.tests) {
        cases.get(entry.projectName)?.push([...path, spec.title].join(" / "));
      }
    }
    for (const child of suite.suites ?? []) collect(child, path);
  }
  for (const suite of report.suites) collect(suite, []);
  const expected = cases.get(PLATFORMS[0])!.sort();
  assert.ok(expected.length > 0);
  for (const [platform, scenarios] of cases) assert.deepEqual(scenarios.sort(), expected, platform);
});
