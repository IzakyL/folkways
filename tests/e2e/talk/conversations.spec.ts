import { expect, test } from "@playwright/test";
import { defineTask, javaTask, tick } from "@izakyl/blockwright-minecraft";
import { launchPair } from "../../shared/harness/pair";
import { newRunId } from "../../shared/harness/run-id";
import { java } from "../../platforms/java";

type Replies = { talk: string; result: string; copied: number };

// Exercise the real play channels on a disposable pair without opening a provider profile.
const start = defineTask<void, boolean>({
  name: "folkways.conversations.start",
  side: "client",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.world.api.PersistentTags",
      "com.google.gson.JsonObject",
      "io.github.izakyl.folkways.assistant.net.ToolNetwork",
      "io.github.izakyl.folkways.assistant.net.ToolRequest",
      java.packets,
      "io.github.izakyl.folkways.talk.TalkNetwork",
      "net.minecraft.client.Minecraft",
    ],
    body: `
var state = PersistentTags.get(((Minecraft) ctx.client()).player);
var id = java.util.UUID.randomUUID();
ToolNetwork.receivers(response -> {
    if (response.requestId().equals(id)) {
        state.putString("assistant_reply", response.result().reply().data().toString());
        state.putString("assistant_scratch", String.valueOf(response.result().scratch()));
    }
}, read -> {});
TalkNetwork.receiver(packet -> state.putString("talk_reply", packet.interaction()));
var view = new JsonObject();
view.addProperty("payload", "x".repeat(70000));
var script = "set('client/scratch/copied', get('client/view')['payload'])\\n"
    + "result = len(get('client/scratch/copied'))";
Packets.sendToServer(new ToolRequest(id, script, view.toString(), "{}", false, "en_us"));
return true;
`,
  }),
});

const speak = defineTask<void, boolean>({
  name: "folkways.conversations.speak",
  side: "server",
  source: javaTask({
    imports: [
      java.packets,
      "io.github.izakyl.folkways.talk.TalkPacket",
      "io.github.izakyl.folkways.talk.Topics",
    ],
    body: `
var player = ctx.server().getPlayerList().getPlayers().get(0);
var speaker = new TalkPacket.Speaker(player.getUUID(), player.getId(),
    new Topics.Topic("smalltalk", true), java.util.Optional.empty());
Packets.sendToPlayer(player,
    new TalkPacket(java.util.UUID.randomUUID(), 100, speaker, speaker, "greeting"));
return true;
`,
  }),
});

const inspect = defineTask<void, Replies>({
  name: "folkways.conversations.inspect",
  side: "client",
  source: javaTask({
    imports: ["com.google.gson.JsonParser", "net.minecraft.client.Minecraft", "io.github.izakyl.folkways.core.world.api.PersistentTags"],
    body: `
var state = PersistentTags.get(((Minecraft) ctx.client()).player);
var scratch = state.${java.tagString("assistant_scratch")};
var copied = 0;
if (!scratch.isEmpty() && !scratch.equals("null")) {
    var object = JsonParser.parseString(scratch).getAsJsonObject();
    if (object.has("copied")) copied = object.get("copied").getAsString().length();
}
return java.util.Map.of("talk", state.${java.tagString("talk_reply")},
    "result", state.${java.tagString("assistant_reply")}, "copied", copied);
`,
  }),
});

test("Talk and Assistant play packets deliver a greeting and a large script reply", async ({}, testInfo) => {
  const run = newRunId();
  const pair = await launchPair({
    config: "blockwright.toml#conversations",
    server: { instance: `conversations-server-${run}` },
    client: { instance: `conversations-client-${run}` },
  });
  try {
    const { server, client } = pair;
    await client.settle({ barrier: true });
    await client.run(start);
    await server.run(speak);
    let replies: Replies;
    for (let attempt = 0; attempt < 40; attempt++) {
      await tick.sprint(server, 2);
      await client.settle({ barrier: true });
      replies = await client.run(inspect);
      if (replies.result && replies.talk) break;
    }
    expect(replies.talk).toBe("greeting");
    expect(replies.result, "No script response").toBeTruthy();
    expect(JSON.parse(replies.result).result, replies.result).toBe(70000);
    expect(replies.copied).toBe(70000);
  } catch (error) {
    pair.failing(error);
    throw error;
  } finally {
    await pair.teardown(testInfo);
  }
});
