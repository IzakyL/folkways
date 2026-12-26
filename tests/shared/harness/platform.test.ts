import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { tracePath } from "./out-paths.ts";
import { PLATFORMS, gameVersion, is1201, platformConfig, target } from "./platform.ts";

test("each E2E worker resolves the same scenario against its own mods and trace directory", () => {
  const previous = process.env.FW_PLATFORM;
  try {
    process.env.FW_PLATFORM = "neoforge1211";
    assert.equal(platformConfig(), "blockwright.toml");
    assert.equal(platformConfig("blockwright.toml#carving"), "blockwright.toml#carving");
    assert.equal(tracePath("e2e", "server"), "tests/out/e2e/neoforge1211/traces/server.ndjson");

    process.env.FW_PLATFORM = "forge1201";
    assert.equal(platformConfig(), "blockwright-forge.toml#e2e");
    assert.equal(platformConfig("blockwright.toml#carving"), "blockwright-forge.toml#chiselsandbits");
    assert.equal(platformConfig("custom.toml#external"), "custom.toml#external");
    assert.equal(tracePath("e2e", "server"), "tests/out/e2e/forge1201/traces/server.ndjson");

    for (const name of PLATFORMS) {
      process.env.FW_PLATFORM = name;
      const { loader, version, config } = target();
      const manifest = readFileSync(config, "utf8");
      assert.equal(name, loader + version.replaceAll(".", ""));
      assert.ok(manifest.includes(`[${loader}]`), config);
      assert.ok(manifest.includes(`minecraft_version = "${version}"`), config);
      assert.equal(gameVersion().java, is1201() ? 17 : version.startsWith("26.") ? 25 : 21);
      assert.equal(platformConfig("blockwright.toml#jei"), `${config}#jei`);
      assert.equal(tracePath("e2e", "server"), `tests/out/e2e/${name}/traces/server.ndjson`);
    }

    process.env.FW_PLATFORM = "invalid";
    assert.throws(() => platformConfig(), /Unknown FW_PLATFORM/);
  } finally {
    if (previous === undefined) delete process.env.FW_PLATFORM;
    else process.env.FW_PLATFORM = previous;
  }
});
