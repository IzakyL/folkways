import assert from "node:assert/strict";
import { test } from "node:test";
import { bodyState, bodyStateNbt, bodyStatePath, persistentData } from "./items.ts";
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
