import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { defineTask, javaTask, launchPair, minecraft } from "./blockwright.mjs";

const handoff = defineTask({
  name: "folkways.forge.createHandoff",
  side: "client",
  source: javaTask({
    imports: ["com.simibubi.create.content.schematics.client.tools.ToolType"],
    body: `
var tools = ToolType.getTools(false);
var handoff = tools.stream().filter(tool -> tool.name().equals("FOLKWAYS_HAND_OFF")).findFirst().orElseThrow();
return !handoff.getDisplayName().getString().isBlank() && !handoff.getDescription().isEmpty();
`,
  }),
});

const agentMod = process.env.FORGE_AGENT;
const id = randomUUID();
const pair = await launchPair({
  config: "blockwright-forge.toml#create",
  loader: "forge",
  server: { agentMod, instance: "create-server-" + id },
  client: { agentMod, instance: "create-client-" + id },
});
try {
  const { client } = minecraft(pair);
  assert.equal(await client.run(handoff), true);
  console.log("Forge Create schematic handoff tool passed");
} finally {
  await pair.close();
}
