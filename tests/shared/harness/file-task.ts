import { readFileSync } from "node:fs";
import type { TaskLimits } from "@izakyl/blockwright-client";
import { defineTask, type MinecraftServer, type TaskTemplate } from "@izakyl/blockwright-minecraft";

// Answers are big (a whole survey, every drawing's report), so the node budget is raised past the task default.
const ANSWER_LIMITS: TaskLimits = { maxDepth: 10, maxNodes: 1_000_000, maxItems: 100_000, maxString: 1_000_000 };

// Define each whole-file task once when its caller loads.
export const fileTask = (name: string, file: string, thread?: "worker") => defineTask<Record<string, unknown>, any>({
  name, side: "server", source: readFileSync(file, "utf8"), timeoutMs: 300_000, limits: ANSWER_LIMITS, ...(thread ? { thread } : {}),
});

export async function runFileTask(
  server: MinecraftServer,
  task: TaskTemplate<Record<string, unknown>, any>,
  args: Record<string, unknown>,
  label: string,
  timeoutMs = 300_000,
  partial = false,
) {
  let value: any;
  try {
    value = await server.run(task, args, { timeoutMs });
  } catch (error) {
    throw new Error(`${label} failed: ${String(error).slice(0, 2000)}`, { cause: error });
  }
  if (value?.ok === false && !partial) throw new Error(`${label} refused: ${JSON.stringify(value).slice(0, 2000)}`);
  return value;
}
