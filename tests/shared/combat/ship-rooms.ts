import { readFileSync } from "node:fs";
import { defineTask } from "@izakyl/blockwright-minecraft";
import type { Vec } from "./rts-fixtures";

/** One room of the combat airship as it stands in the world: its pattern, bounds and the blocks it holds. */
export type ShipRoom = { id: string; pattern: string; min: Vec; max: Vec; blocks: Record<string, number> };
export type CombatShip = { rooms: ShipRoom[]; labels: Record<string, Vec[]>; blocks: number; building: string };

/**
 * Sets down an airship of every combat room at the corner (see ShipRooms.java); with a colony it is the colony's
 * finished building, its stations facilities of Control. Needs the visual-ship-rooms profile's mods.
 */
export const COMBAT_SHIP = defineTask<Vec & { colony: string; stamp: 0 | 1 }, CombatShip>({
  name: "folkways.ship-rooms.combat-ship", side: "server",
  timeoutMs: 60_000,
  source: readFileSync("tests/shared/combat/ShipRooms.java", "utf8"),
});

/** The pattern of each combat room, and the blocks (by id pattern) that show it is that room. */
export const ROOM_SIGNS: Record<string, RegExp[]> = {
  ship_gun_deck: [/^folkways_vanilla:gun_director$/, /^createbigcannons:cannon_mount$/, /^minecraft:barrel$/],
  ship_magazine: [/^create:encased_fan$/, /^create:chute$/],
  ship_bomb_bay: [/^folkways_vanilla:bomb_rack$/],
  ship_cargo_hold: [/^create:item_vault$/],
  ship_winch: [/^folkways_vanilla:winch_drum$/, /^create:rope_pulley$/],
  ship_lookout: [/^folkways_vanilla:spotting_scope$/, /^create:brown_seat$/],
  ship_medbay: [/_bed$/, /^minecraft:brewing_stand$/],
  ship_droppod: [/^folkways_vanilla:drop_pod_launcher$/],
};

export const centreOf = (room: ShipRoom): Vec => ({ x: (room.min.x + room.max.x + 1) / 2,
  y: (room.min.y + room.max.y + 1) / 2, z: (room.min.z + room.max.z + 1) / 2 });
