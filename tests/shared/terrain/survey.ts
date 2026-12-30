import type { MinecraftServer } from "@izakyl/blockwright-minecraft";
import { fileTask, runFileTask } from "../harness/file-task.ts";
import type { Box, Relief, Survey } from "./relief.ts";

// The relief only samples the generator's noise, so it reads off the server thread: minutes of it there would stall
// the server long enough for the client to time out.
const RELIEF = fileTask("folkways.bench.relief", "tests/shared/terrain/Relief.java", "worker");
const SURVEY = fileTask("folkways.bench.survey", "tests/shared/terrain/Survey.java");

const flat = (rows: string[]) => rows.flatMap((r) => r.split(",").map(Number));

export async function relief(server: MinecraftServer, box: Box, step: number): Promise<Relief & { ms: number }> {
  const started = Date.now();
  const read = await runFileTask(server, RELIEF, { ...box, step }, "relief", 600_000);
  return { ...read, height: flat(read.height), kind: flat(read.kind), ms: Date.now() - started };
}

// Read in strips a few chunks wide: each strip generates its chunks on the server thread, and a whole town's box at
// once would hold that thread for minutes, long enough for the client to time out.
const SURVEY_STRIP = 32;

export async function survey(server: MinecraftServer, box: Box): Promise<Survey & { generate_ms: number }> {
  const ground: number[] = [], water: number[] = [], cover: number[] = [];
  let generate_ms = 0, sea = 0;
  // Rows run x outer, so strips across x join end to end.
  for (let x = box.minX; x <= box.maxX; x += SURVEY_STRIP) {
    const strip = { ...box, minX: x, maxX: Math.min(box.maxX, x + SURVEY_STRIP - 1) };
    const read = await runFileTask(server, SURVEY, strip, "survey", 600_000);
    ground.push(...flat(read.ground));
    water.push(...flat(read.water));
    cover.push(...flat(read.cover));
    generate_ms += Number(read.generate_ms ?? 0);
    sea = read.sea;
  }
  const width = box.maxX - box.minX + 1, depth = box.maxZ - box.minZ + 1;
  if (ground.length !== width * depth) throw new Error(`survey came back with ${ground.length} of ${width * depth} columns`);
  return { minX: box.minX, minZ: box.minZ, width, depth, ground, water, cover, sea, generate_ms };
}
