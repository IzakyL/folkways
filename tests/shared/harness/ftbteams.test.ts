import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { PLATFORMS, target } from "./platform.ts";
import { unavailableIntegration } from "./profiles.ts";

test("the party handoff scenario has both sides of the FTB Teams dependency chain", () => {
  const previous = process.env.FW_PLATFORM;
  try {
    for (const platform of PLATFORMS) {
      process.env.FW_PLATFORM = platform;
      const manifest = readFileSync(target().config, "utf8");
      const reason = unavailableIntegration(platform, "ftbteams", manifest);
      if (platform === "fabric2641") {
        assert.match(reason!, /ftbteams/);
        continue;
      }

      assert.equal(reason, undefined);
      const fixture = manifest.split("[profile.ftbteams.mods]")[1]?.split("\n[")[0];
      assert.ok(fixture, platform);
      const dependencies = ["ftbteams", "ftblibrary"];
      if (platform !== "neoforge2612") dependencies.push("architectury");
      for (const mod of dependencies) {
        assert.ok(manifest.includes(`[mods.${mod}]`), `${platform}: ${mod}`);
        assert.ok(fixture.includes(`${mod} = { target = ["server", "client"] }`), `${platform}: ${mod}`);
      }
    }
  } finally {
    if (previous === undefined) delete process.env.FW_PLATFORM;
    else process.env.FW_PLATFORM = previous;
  }
});
