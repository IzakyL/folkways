import { readFileSync } from "node:fs";
import { defineTask } from "@izakyl/blockwright-minecraft";
import type { Vec } from "./rts-fixtures";

/**
 * Sets a platform carrying one of each combat station down with its north-west corner at the point, as a finished
 * building of the colony, its first resident up there as the gunner (see Stations.java). Needs the visual-stations profile's mods.
 */
export const STATIONS = defineTask<Vec & { colony: string },
  Record<"drop_pod_launcher" | "bomb_bay" | "winch" | "gun_deck", Vec>>({
  name: "folkways.combat.stations", side: "server",
  timeoutMs: 60_000,
  source: readFileSync("tests/shared/combat/Stations.java", "utf8"),
});
