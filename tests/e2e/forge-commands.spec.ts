import { test } from "@playwright/test";
import { isForge } from "../shared/harness/platform";

// These exercise Forge's ColonyCommands and stock-target panel. The planner's
// Orders.keep API and shared Colony Book tools have their own cross-version specs.
const commands = [
  ["@haul", "the Forge stock command preserves tagged cargo across a restart", () => import("../platforms/forge1201/haul.mjs")],
  ["@production", "Forge workshop commands craft and release stock targets", () => import("../platforms/forge1201/production.mjs")],
  ["@panel", "the Forge stock panel changes targets and workforce assignments", () => import("../platforms/forge1201/panel.mjs")],
  ["@book", "the Forge book gestures register a store and recruit a resident", () => import("../platforms/forge1201/book.mjs")],
] as const;

for (const [tag, title, load] of commands) {
  test(title, { tag }, async () => {
    test.skip(!isForge(), "This command and stock-target API is specific to Forge ColonyCommands.");
    await (await load()).runScenario();
  });
}
