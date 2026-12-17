import { spawnSync } from "node:child_process";
import { fileURLToPath } from "node:url";
import { test } from "node:test";

// Separate processes keep driver state isolated. Run serially so only one game pair needs memory.
const groups = {
  server: ["production", "haul", "patterns", "create", "cbc", "cookery", "ae2", "refined", "frames",
    "airline", "airline --vs2", "weapons", "storage"],
  client: ["book", "panel", "create-client", "client-ui", "conversations", "sandbox"],
  compatibility: [
    "storage_ae2", "carts", "golems", "chiselsandbits", "storage_toms", "accessories", "curios",
    "emi", "jei", "jech", "shoulder", "appleskin",
  ].map(profile => "client-ui " + profile),
};
const selected = process.argv.slice(2);
for (const group of selected.length ? selected : Object.keys(groups)) {
  if (!Object.hasOwn(groups, group)) throw new Error("Expected server, client or compatibility, got " + group);
  for (const suite of groups[group]) {
    test(suite, () => {
      const [name, ...args] = suite.split(" ");
      const file = fileURLToPath(new URL(name + ".mjs", import.meta.url));
      const result = spawnSync(process.execPath, [file, ...args], { stdio: "inherit" });
      if (result.error) throw result.error;
      if (result.status !== 0) throw new Error(suite + " exited with " + (result.signal ?? result.status));
    });
  }
}
