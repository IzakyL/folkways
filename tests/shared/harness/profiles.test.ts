import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { PLATFORMS, platformConfig, target, unavailableProfile } from "./platform.ts";
import { serverProfile, unavailableIntegration } from "./profiles.ts";

test("only reviewed integration gaps can skip a shared scenario", () => {
  for (const platform of PLATFORMS) {
    for (const profile of ["", "default", "rts", "e2e", "talk", "airline", "jei-typo", "other-sable"]) {
      assert.equal(unavailableIntegration(platform, profile, ""), undefined, `${platform}#${profile}`);
    }
  }
  assert.match(unavailableIntegration("fabric1211", "cbc", "")!, /create/);
  assert.match(unavailableIntegration("forge1201", "cookery-sable", "")!, /sable/);
  assert.equal(unavailableIntegration("fabric1211", "sable", ""), undefined);
  assert.equal(unavailableIntegration("forge1201", "diorama", ""), undefined);
  assert.equal(unavailableIntegration("forge1201", "jech5", ""), undefined);
});

test("declaring a profile or its dependency restores execution even when the fixture is broken", () => {
  for (const header of ["[profile.emi.mods]", "[profile.emi]", "[mods.emi]"]) {
    assert.equal(unavailableIntegration("fabric2641", "emi", header), undefined);
  }
  assert.match(unavailableIntegration("fabric2641", "emi", "[profile.emissions.mods]")!, /emi/);
});

test("actual manifests distinguish missing integrations from unconfigured scenarios", () => {
  const previous = process.env.FW_PLATFORM;
  try {
    process.env.FW_PLATFORM = "fabric2641";
    assert.match(unavailableProfile(platformConfig("blockwright.toml#emi"))!, /emi.*fabric2641/);
    assert.equal(unavailableProfile(platformConfig("blockwright.toml#jei")), undefined);
    assert.equal(unavailableProfile("custom.toml#emi"), undefined);
    assert.equal(unavailableProfile(platformConfig("blockwright.toml#shoulder")), undefined);
    assert.throws(() => platformConfig("blockwright.toml#jei#unknown"), /Invalid Blockwright config/);

    process.env.FW_PLATFORM = "fabric1201";
    assert.equal(unavailableProfile(platformConfig("blockwright.toml#create")), undefined);
    assert.equal(unavailableProfile(platformConfig("blockwright.toml#cbc")), undefined);

    process.env.FW_PLATFORM = "neoforge2612";
    assert.match(unavailableProfile(platformConfig("blockwright.toml#emi"))!, /emi.*neoforge2612/);
    assert.equal(unavailableProfile(platformConfig("blockwright.toml#jei")), undefined);
  } finally {
    if (previous === undefined) delete process.env.FW_PLATFORM;
    else process.env.FW_PLATFORM = previous;
  }
});

test("dedicated server scenarios select the actual integration before deciding availability", () => {
  for (const name of ["cbc", "create"]) {
    assert.equal(serverProfile("neoforge1211", { forge: name }), undefined);
    for (const platform of ["forge1201", "fabric1201", "fabric1211", "neoforge2612"] as const) {
      assert.equal(serverProfile(platform, { forge: name }), name);
    }
  }
  assert.equal(serverProfile("fabric1211", { forge: "storage_ae2", neoforge: "ae2" }), "ae2");
});

test("Cookery appliances run independently of the optional Tavern counter", () => {
  const previous = process.env.FW_PLATFORM;
  try {
    for (const platform of PLATFORMS) {
      process.env.FW_PLATFORM = platform;
      const cookery = unavailableProfile(platformConfig("blockwright.toml#cookery"));
      const native = unavailableProfile(platformConfig("blockwright.toml#cookery-native"));
      const tavern = unavailableProfile(platformConfig("blockwright.toml#cookery-tavern"));
      if (platform === "fabric12111" || platform === "fabric2641" || platform === "neoforge2612") {
        assert.match(cookery!, /kaleidoscope_cookery/);
        assert.match(native!, /kaleidoscope_cookery/);
      } else {
        assert.equal(cookery, undefined, platform);
        assert.equal(native, undefined, platform);
      }
      if (platform === "forge1201" || platform === "neoforge1211") {
        assert.equal(tavern, undefined, platform);
      } else {
        assert.match(tavern!, /kaleidoscope_tavern/);
      }
      assert.equal(unavailableProfile(platformConfig("blockwright.toml#cookery-unknown")), undefined);
    }
    assert.equal(unavailableIntegration("fabric1211", "cookery-tavern", "[mods.kaleidoscope_tavern]"), undefined);
  } finally {
    if (previous === undefined) delete process.env.FW_PLATFORM;
    else process.env.FW_PLATFORM = previous;
  }
});

test("shared integration scenarios resolve to a declared profile or a reviewed upstream gap", () => {
  const previous = process.env.FW_PLATFORM;
  try {
    for (const platform of PLATFORMS) {
      process.env.FW_PLATFORM = platform;
      const profiles = [
        "talk", "assistant-live", "assistant-screenshot", "conversations", "rts",
        "jei", "emi", "jech", "jech5", "shoulder", "diorama", "iris", "appleskin",
        "ftbteams", "sable", "create", "rail-map", "carving", "accessories", "curios", "golems", "carts",
        "storage_toms", "storage_drawers", "storage_functional", "storage_colossal",
        "storage_sophisticated", "storage_backpacks", "storage_qio", "storage_createStorage",
        "ae2", platform === "forge1201" ? "storage_rs" : "rs2",
        "tacz", "tacz_models", "warfare", "warfare-rts", "epicfight", "epicfight-guest", "epicfight-acceptance",
      ];
      const manifest = readFileSync(target().config, "utf8");
      for (const profile of profiles) {
        const config = platformConfig("blockwright.toml#" + profile);
        const resolved = config.split("#")[1];
        const declared = manifest.includes(`[profile.${resolved}.`) || manifest.includes(`[profile.${resolved}]`);
        if (declared) assert.equal(unavailableProfile(config), undefined, config);
        else assert.ok(unavailableProfile(config), `Missing fixture or unreviewed gap: ${config}`);
      }
    }
  } finally {
    if (previous === undefined) delete process.env.FW_PLATFORM;
    else process.env.FW_PLATFORM = previous;
  }
});

test("every Create client can open the train map with Xaero installed", () => {
  const previous = process.env.FW_PLATFORM;
  try {
    for (const platform of PLATFORMS) {
      process.env.FW_PLATFORM = platform;
      const manifest = readFileSync(target().config, "utf8");
      if (unavailableIntegration(platform, "create", manifest)) continue;
      const fixture = manifest.split("[profile.rail-map.mods]")[1]?.split("\n[")[0];
      assert.ok(fixture, platform);
      assert.ok(fixture.includes('create = { target = ["server", "client"] }'), platform);
      assert.ok(fixture.includes('xaeroworldmap = { target = ["client"] }'), platform);
      assert.ok(manifest.includes("[mods.xaeroworldmap]"), platform);
    }
  } finally {
    if (previous === undefined) delete process.env.FW_PLATFORM;
    else process.env.FW_PLATFORM = previous;
  }
});
