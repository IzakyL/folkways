import { BlockwrightDriver } from "@izakyl/blockwright-client";
import { test } from "@playwright/test";
import path from "node:path";
import { ensureOut } from "../shared/harness/out-paths";
import { isForge, platform } from "../shared/harness/platform";
import { buildMod } from "../shared/harness/setup";

test("prepare the selected game version", async ({}, info) => {
  process.env.FW_PLATFORM = info.project.metadata.platform;
  if (isForge() && !("launch" in BlockwrightDriver.prototype)) {
    throw new Error("Forge E2E requires a development build of Blockwright with Forge support.");
  }
  ensureOut("e2e");
  buildMod(platform());

  // Keep Gradle's JDK independent of the game runtime.
  const javaHome = isForge() ? process.env.JAVA17_HOME : process.env.JAVA21_HOME;
  if (javaHome) {
    process.env.PATH = path.join(javaHome, "bin") + path.delimiter + process.env.PATH;
  }
});
