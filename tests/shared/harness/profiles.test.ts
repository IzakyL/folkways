import assert from "node:assert/strict";
import { test } from "node:test";
import { PLATFORMS, platformConfig, unavailableProfile } from "./platform.ts";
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
