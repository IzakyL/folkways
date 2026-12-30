import assert from "node:assert/strict";
import { existsSync, readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { test } from "node:test";
import { tracePath } from "./out-paths.ts";
import { PLATFORMS, gameVersion, is1201, platformConfig, target, targets } from "./platform.ts";

test("the platform catalog covers every build and its wrapper", () => {
  const builds = readdirSync("mods/platform").filter(name => existsSync(`mods/platform/${name}/settings.gradle`));
  assert.deepEqual([...PLATFORMS].sort(), builds.sort());
  for (const name of PLATFORMS) {
    const { wrapper, buildJava, config } = targets[name];
    assert.ok(existsSync(wrapper), wrapper);
    assert.ok(existsSync(wrapper + ".bat"), wrapper);
    assert.ok(Number.isInteger(buildJava) && buildJava > 0, name);
    assert.equal(config, name === "neoforge1211" ? "blockwright.toml" : `tests/platforms/${name}/blockwright.toml`);
  }
});

test("each E2E worker resolves the same scenario against its own mods and trace directory", () => {
  const previous = process.env.FW_PLATFORM;
  try {
    process.env.FW_PLATFORM = "neoforge1211";
    assert.equal(platformConfig(), "blockwright.toml");
    assert.equal(platformConfig("blockwright.toml#carving"), "blockwright.toml#carving");
    assert.equal(tracePath("e2e", "server"), path.resolve("tests/out/e2e/neoforge1211/traces/server.ndjson"));

    process.env.FW_PLATFORM = "forge1201";
    assert.equal(platformConfig(), "tests/platforms/forge1201/blockwright.toml#e2e");
    assert.equal(platformConfig("blockwright.toml#carving"), "tests/platforms/forge1201/blockwright.toml#chiselsandbits");
    assert.equal(platformConfig("custom.toml#external"), "custom.toml#external");
    assert.equal(tracePath("e2e", "server"), path.resolve("tests/out/e2e/forge1201/traces/server.ndjson"));

    for (const name of PLATFORMS) {
      process.env.FW_PLATFORM = name;
      const { loader, version, config } = target();
      const manifest = readFileSync(config, "utf8");
      assert.equal(name, loader + version.replaceAll(".", ""));
      assert.ok(manifest.includes(`[${loader}]`), config);
      assert.ok(manifest.includes(`minecraft_version = "${version}"`), config);
      assert.equal(gameVersion().java, is1201() ? 17 : version.startsWith("26.") ? 25 : 21);
      assert.equal(platformConfig("blockwright.toml#jei"), `${config}#jei`);
      assert.equal(tracePath("e2e", "server"), path.resolve(`tests/out/e2e/${name}/traces/server.ndjson`));
    }

    process.env.FW_PLATFORM = "invalid";
    assert.throws(() => platformConfig(), /Unknown FW_PLATFORM/);
  } finally {
    if (previous === undefined) delete process.env.FW_PLATFORM;
    else process.env.FW_PLATFORM = previous;
  }
});
