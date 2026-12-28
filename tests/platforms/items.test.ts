import assert from "node:assert/strict";
import { test } from "node:test";
import { blockColonyPath, bodyState, bodyStateNbt, bodyStatePath, entityNameNbt, persistentData, playerColonyPath } from "./items.ts";
import { PLATFORMS, target } from "../shared/harness/platform.ts";

test("resident probes read and write the same attachment in every game version", () => {
  const previous = process.env.FW_PLATFORM;
  try {
    for (const name of PLATFORMS) {
      process.env.FW_PLATFORM = name;
      const state = { Pack: { Items: [] } };
      const resident = { State: state };
      const { loader } = target();
      const nbt = {
        fabric: { "fabric:attachments": { "folkways_core:resident": resident } },
        forge: { ForgeCaps: { "folkways_core:resident": resident } },
        neoforge: { "neoforge:attachments": { "folkways_core:body_state": state } },
      }[loader];
      assert.equal(bodyState(nbt), state, name);
      assert.equal(bodyState({}), undefined, name);
      assert.deepEqual(JSON.parse(`{${bodyStateNbt('"Pack":{"Items":[]}')}}`), nbt, name);
      assert.equal(bodyStatePath(true).replaceAll('"', ""), bodyStatePath(), name);
      assert.equal(playerColonyPath(), {
        fabric: '"fabric:attachments"."folkways_core:player_data"."folkways_core:current_colony"',
        forge: 'ForgeData.PlayerPersisted."folkways_core:current_colony"',
        neoforge: '"neoforge:attachments"."folkways_core:current_colony"',
      }[loader], name);
      assert.equal(blockColonyPath(), {
        fabric: '"fabric:attachments"."folkways_core:colony_member"',
        forge: 'ForgeData."folkways_core:colony"',
        neoforge: '"neoforge:attachments"."folkways_core:colony_member"',
      }[loader], name);
      assert.equal(persistentData(), {
        fabric: '"fabric:attachments"."folkways_core:data"',
        forge: "ForgeData",
        neoforge: "NeoForgeData",
      }[loader], name);
    }
  } finally {
    if (previous === undefined) delete process.env.FW_PLATFORM;
    else process.env.FW_PLATFORM = previous;
  }
});

test("an entity's name is written as the game version reads it", () => {
  const previous = process.env.FW_PLATFORM;
  try {
    for (const name of PLATFORMS) {
      process.env.FW_PLATFORM = name;
      const json = ["neoforge1211", "forge1201", "fabric1201", "fabric1211"].includes(name);
      assert.equal(entityNameNbt("Aimed At"), json ? `'"Aimed At"'` : '"Aimed At"', name);
    }
  } finally {
    if (previous === undefined) delete process.env.FW_PLATFORM;
    else process.env.FW_PLATFORM = previous;
  }
});
