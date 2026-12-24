import { readFileSync } from "node:fs";
import { defineTask } from "@izakyl/blockwright-minecraft";
import type { Vec } from "./rts-fixtures";

/** Places a launch tube on a platform and returns the position of the tube. */
export const LAUNCH_TUBE = defineTask<Vec & { colony: string }, Vec>({
  name: "folkways.combat.stations", side: "server",
  timeoutMs: 60_000,
  source: readFileSync("tests/shared/combat/Stations.java", "utf8"),
});
