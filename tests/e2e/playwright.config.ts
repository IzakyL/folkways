import "../shared/harness/env";
import { defineConfig } from "@izakyl/blockwright-test";
import { DEFAULT_BUDGET } from "../shared/harness/budgets";
import { ABOARD } from "../shared/harness/aboard";
import { PLATFORMS } from "../shared/harness/platform";

export default defineConfig({
  globalSetup: "./global-setup.ts",
  testDir: ".",
  outputDir: "../out/e2e/playwright",
  timeout: DEFAULT_BUDGET,
  workers: 1,
  fullyParallel: true,
  retries: 0,
  projects: PLATFORMS.flatMap(name => [
    {
      name: `build-${name}`,
      testMatch: "**/platform.setup.ts",
      metadata: { platform: name },
    },
    {
      name,
      dependencies: [`build-${name}`],
      testMatch: "**/*.spec.ts",
      // A twin spec's aboard test runs in the Sable suite.
      grepInvert: ABOARD,
    },
  ]),
});
