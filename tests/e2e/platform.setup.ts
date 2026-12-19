import { BlockwrightDriver } from "@izakyl/blockwright-client";
import { test } from "@playwright/test";
import path from "node:path";
import { ensureOut } from "../shared/harness/out-paths";
import { gameVersion, platform } from "../shared/harness/platform";
import { buildMod } from "../shared/harness/setup";

test("prepare the selected game version", async ({}, info) => {
  process.env.FW_PLATFORM = info.project.metadata.platform;
  if (platform() !== "neoforge1211" && !("launch" in BlockwrightDriver.prototype)) {
    throw new Error(`${platform()} E2E requires a multi-loader development build of Blockwright.`);
  }
  ensureOut("e2e");
  buildMod(platform());

  // Keep Gradle's JDK independent of the game runtime.
  const javaHome = process.env[`JAVA${gameVersion().java}_HOME`];
  if (javaHome) {
    process.env.PATH = path.join(javaHome, "bin") + path.delimiter + process.env.PATH;
  }
});
