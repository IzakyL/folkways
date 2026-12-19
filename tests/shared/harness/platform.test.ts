import assert from "node:assert/strict";
import { test } from "node:test";
import { tracePath } from "./out-paths.ts";
import { platformConfig } from "./platform.ts";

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

    process.env.FW_PLATFORM = "invalid";
    assert.throws(() => platformConfig(), /Unknown FW_PLATFORM/);
  } finally {
    if (previous === undefined) delete process.env.FW_PLATFORM;
    else process.env.FW_PLATFORM = previous;
  }
});
