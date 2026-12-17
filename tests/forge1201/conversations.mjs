import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { defineTask, javaTask, launchPair, minecraft, tick } from "./blockwright.mjs";

// Exercise the real play channels on a disposable pair without opening a provider profile.
const start = defineTask({
  name: "folkways.forge.conversations.start",
  side: "client",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.assistant.net.ToolNetwork",
      "io.github.izakyl.folkways.assistant.net.ToolRequest",
      "io.github.izakyl.folkways.core.forge.net.PacketDistributor",
      "io.github.izakyl.folkways.talk.TalkNetwork",
      "net.minecraft.client.Minecraft",
    ],
    body: `
var state = ((Minecraft) ctx.client()).player.getPersistentData();
var id = java.util.UUID.randomUUID();
ToolNetwork.receivers(response -> {
    if (response.requestId().equals(id)) {
        state.putString("assistant_reply", response.result().reply().data().toString());
        state.putString("assistant_scratch", String.valueOf(response.result().scratch()));
    }
}, read -> {});
TalkNetwork.receiver(packet -> state.putString("talk_reply", packet.interaction()));
var view = new com.google.gson.JsonObject();
view.addProperty("payload", "x".repeat(70000));
var script = "set('client/scratch/copied', get('client/view')['payload'])\\n"
    + "result = len(get('client/scratch/copied'))";
PacketDistributor.sendToServer(new ToolRequest(id, script, view.toString(), "{}", false, "en_us"));
return true;
`,
  }),
});

const speak = defineTask({
  name: "folkways.forge.conversations.speak",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.forge.net.PacketDistributor",
      "io.github.izakyl.folkways.talk.TalkPacket",
      "io.github.izakyl.folkways.talk.Topics",
    ],
    body: `
var player = ctx.server().getPlayerList().getPlayers().get(0);
var speaker = new TalkPacket.Speaker(player.getUUID(), player.getId(),
    new Topics.Topic("smalltalk", true), java.util.Optional.empty());
PacketDistributor.sendToPlayer(player,
    new TalkPacket(java.util.UUID.randomUUID(), 100, speaker, speaker, "greeting"));
return true;
`,
  }),
});

const inspect = defineTask({
  name: "folkways.forge.conversations.inspect",
  side: "client",
  source: javaTask({
    imports: ["net.minecraft.client.Minecraft"],
    body: `
var state = ((Minecraft) ctx.client()).player.getPersistentData();
var scratch = state.getString("assistant_scratch");
var copied = 0;
if (!scratch.isEmpty() && !scratch.equals("null")) {
    var object = com.google.gson.JsonParser.parseString(scratch).getAsJsonObject();
    if (object.has("copied")) copied = object.get("copied").getAsString().length();
}
return java.util.Map.of("talk", state.getString("talk_reply"),
    "result", state.getString("assistant_reply"), "copied", copied);
`,
  }),
});

const agentMod = process.env.FORGE_AGENT;
const id = randomUUID();
const pair = await launchPair({
  config: "blockwright-forge.toml",
  loader: "forge",
  server: { agentMod, instance: `conversation-server-${id}` },
  client: { agentMod, instance: `conversation-client-${id}` },
});
try {
  const { server, client } = minecraft(pair);
  await client.settle({ barrier: true });
  await client.run(start);
  await server.run(speak);
  let state;
  for (let attempt = 0; attempt < 40; attempt++) {
    await tick.sprint(server, 2);
    await client.settle({ barrier: true });
    state = await client.run(inspect);
    if (state.result && state.talk) break;
  }
  assert.equal(state.talk, "greeting");
  assert.ok(state.result, "No script response");
  assert.equal(JSON.parse(state.result).result, 70000, state.result);
  assert.equal(state.copied, 70000);
  console.log("Talk and Assistant play packets and fragmented script results passed");
} finally {
  await pair.close();
}
