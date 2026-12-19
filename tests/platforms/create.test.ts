import assert from "node:assert/strict";
import { test } from "node:test";
import { conductorSeatPos, heldSchedulePath, trainSchedule } from "./create.ts";

test("Create schedules use the same storage for handoff and return on each supported loader", () => {
  const previous = process.env.FW_PLATFORM;
  try {
    for (const platform of ["forge1201", "fabric1201"]) {
      process.env.FW_PLATFORM = platform;
      assert.equal(trainSchedule("Entries:[]"), "create:schedule{Schedule:{Entries:[]}}");
      assert.equal(heldSchedulePath(), "SelectedItem.tag.Schedule");
    }
    process.env.FW_PLATFORM = "neoforge1211";
    assert.equal(trainSchedule("Entries:[]"), "create:schedule[create:train_schedule={Entries:[]}]");
    assert.equal(heldSchedulePath(), 'SelectedItem.components."create:train_schedule"');
  } finally {
    if (previous === undefined) delete process.env.FW_PLATFORM;
    else process.env.FW_PLATFORM = previous;
  }
});

test("Create conductor seat positions decode legacy compounds and modern int arrays", () => {
  const seat = { x: -2, y: 0, z: 3 };
  assert.deepEqual(conductorSeatPos([{ Pos: { X: -2, Y: 0, Z: 3 }, Forward: true }]), seat);
  assert.deepEqual(conductorSeatPos([{ Pos: [-2, 0, 3], Forward: true }]), seat);
  assert.equal(conductorSeatPos([{ Pos: { X: 1, Y: 2 } }]), undefined);
  assert.equal(conductorSeatPos([]), undefined);
});
