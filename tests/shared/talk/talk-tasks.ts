import { isForge, target, usesValueInput } from "../harness/platform";
import { defineTask, javaTask } from "@izakyl/blockwright-minecraft";

// Tasks that set up and read resident conversations, shared by the talk e2e and visual suites.

// Read the exchange the actual client renderer consumes, including its localized line and anchor entity.
export const EXCHANGE = defineTask<void, { count: number; line: number; mode: string; speaker: string; anchor: string; rendered: boolean; key: string; text: string; first: string; second: string }>({
  name: "folkways.talk.e2e.exchange", side: "client", source: javaTask({
    imports: ["net.minecraft.client.Minecraft", "net.minecraft.network.chat.Component", "io.github.izakyl.folkways.talk.TalkLines", "io.github.izakyl.folkways.talk.TalkPacket"], body: `
var field = Class.forName("io.github.izakyl.folkways.talk.client.TalkClient").getDeclaredField("EXCHANGES");
field.setAccessible(true); var exchanges = (java.util.List<?>)field.get(null);
if (exchanges.isEmpty()) return Map.of("count", 0, "line", -1, "mode", "none", "speaker", "", "anchor", "", "rendered", false, "key", "", "text", "", "first", "", "second", "");
var exchange = exchanges.get(0); var packetMethod = exchange.getClass().getDeclaredMethod("packet"); packetMethod.setAccessible(true);
var startedMethod = exchange.getClass().getDeclaredMethod("started"); startedMethod.setAccessible(true);
var packet = (TalkPacket)packetMethod.invoke(exchange); long started = (long)startedMethod.invoke(exchange);
var lineStartField = exchange.getClass().getDeclaredField("lineStart"); lineStartField.setAccessible(true);
var requestField = exchange.getClass().getDeclaredField("request"); requestField.setAccessible(true);
var attemptedField = exchange.getClass().getDeclaredField("attempted"); attemptedField.setAccessible(true);
var generatedField = exchange.getClass().getDeclaredField("generated"); generatedField.setAccessible(true);
var generated = (java.util.List<?>)generatedField.get(exchange); boolean waiting = requestField.get(exchange) != null;
int line = (int)((Minecraft.getInstance().level.getGameTime() - lineStartField.getLong(exchange)) / 100);
var selected = TalkLines.line(packet, line); var speaker = selected.speaker(); var key = selected.key();
String text = Component.translatable(key).getString();
if (generated != null && line < generated.size()) {
 var item = generated.get(line); var speakerMethod = item.getClass().getDeclaredMethod("speaker");
 var textMethod = item.getClass().getDeclaredMethod("text"); speakerMethod.setAccessible(true); textMethod.setAccessible(true);
 var id = (UUID)speakerMethod.invoke(item); speaker = id.equals(packet.first().id()) ? packet.first() : packet.second();
 text = (String)textMethod.invoke(item); key = "";
}
var entityMethod = Class.forName("io.github.izakyl.folkways.talk.client.TalkClient").getDeclaredMethod("entity", int.class, UUID.class);
entityMethod.setAccessible(true);
var entity = (net.minecraft.world.entity.Entity)entityMethod.invoke(null, speaker.entityId(), speaker.id());
var inks = Class.forName("io.github.izakyl.folkways.core.front.client.WorldCards").getDeclaredField("INKS"); inks.setAccessible(true);
return Map.of("count", exchanges.size(), "line", line, "mode", !attemptedField.getBoolean(exchange) ? "pending" : waiting ? "waiting" : generated == null ? "template" : "ai",
 "speaker", speaker.id().toString(), "key", key, "text", text, "anchor", entity == null ? "" : entity.getUUID().toString(),
 "rendered", ((Map<?, ?>)inks.get(null)).containsKey(text), "first", packet.first().id().toString(), "second", packet.second().id().toString());
` }),
});
// Verify the tracked client entities, camera and positions before announcing the session.
export const SCENE = defineTask<{ first: string; second: string; x: number; y: number; z: number; half: number }, boolean>({
  name: "folkways.talk.e2e.scene", side: "client", source: javaTask({ imports: ["net.minecraft.client.Minecraft", "net.minecraft.world.phys.Vec3"], body: `
var mc = Minecraft.getInstance(); var args = Args.of(ctx); var level = mc.level;
if (level == null || mc.player == null) return false;
net.minecraft.world.entity.Entity a = null, b = null;
for (var entity : level.entitiesForRendering()) {
 if (entity.getUUID().toString().equals(args.string("first"))) a = entity;
 if (entity.getUUID().toString().equals(args.string("second"))) b = entity;
}
if (a == null || b == null) return false;
var first = new Vec3(args.number("x") - args.number("half"), args.number("y"), args.number("z"));
var second = new Vec3(args.number("x") + args.number("half"), args.number("y"), args.number("z"));
var camera = mc.gameRenderer.${target().version === "26.4.1" ? "mainCamera" : "getMainCamera"}(); var eye = camera.${usesValueInput() ? "position" : "getPosition"}();
var forward = new Vec3(camera.${usesValueInput() ? "forwardVector" : "getLookVector"}());
return a.position().distanceTo(first) < 0.3 && b.position().distanceTo(second) < 0.3
 && Math.abs(a.distanceTo(b) - 2 * args.number("half")) < 0.3
 && forward.dot(a.getBoundingBox().getCenter().subtract(eye).normalize()) > 0.9
 && forward.dot(b.getBoundingBox().getCenter().subtract(eye).normalize()) > 0.9;
` }) });
export const PLACE = defineTask<{ first: string; second: string; x: number; y: number; z: number; half: number }, boolean>({
  name: "folkways.talk.e2e.place", side: "server", source: javaTask({ imports: ["io.github.izakyl.folkways.vanilla.person.ResidentEntity", "net.minecraft.world.phys.Vec3"], body: `
var level = ctx.server().overworld(); var args = Args.of(ctx);
var a = (ResidentEntity)level.getEntity(UUID.fromString(args.string("first")));
var b = (ResidentEntity)level.getEntity(UUID.fromString(args.string("second")));
for (var person : List.of(a, b)) { person.setNoAi(true); person.getNavigation().stop(); person.setDeltaMovement(Vec3.ZERO); }
a.teleportTo(args.number("x") - args.number("half"), args.number("y"), args.number("z"));
b.teleportTo(args.number("x") + args.number("half"), args.number("y"), args.number("z"));
for (var person : List.of(a, b)) { person.setYRot(180); person.setYHeadRot(180); person.setYBodyRot(180); }
return true;
` }) });
export const NAME_VISIBLE = defineTask<{ uuid: string }, boolean>({
  name: "folkways.talk.e2e.name-visible", side: "client", source: javaTask({
    imports: ["net.minecraft.client.Minecraft"], body: `
var level = Minecraft.getInstance().level;
if (level == null) return false;
for (var entity : level.entitiesForRendering()) {
 if (entity.getUUID().toString().equals(Args.of(ctx).string("uuid"))) {
  return entity.isCustomNameVisible() && entity.getCustomName() != null
   && entity.getCustomName().getString().equals("Speaker");
 }
}
return false;
` }),
});
export const START = defineTask<{ colony: string; first: string; second: string }, boolean>({ name: "folkways.talk.e2e.start", side: "server", source: javaTask({
  imports: ["io.github.izakyl.folkways.core.front.engine.colony.ColonyGround", "io.github.izakyl.folkways.vanilla.person.ResidentEntity", "io.github.izakyl.folkways.core.work.api.Worker", "io.github.izakyl.folkways.core.work.api.Urge", "io.github.izakyl.folkways.core.work.api.Node", "io.github.izakyl.folkways.core.work.api.ToolNeed", "io.github.izakyl.folkways.core.work.api.Placement", "io.github.izakyl.folkways.core.resident.api.Doing", "io.github.izakyl.folkways.core.work.api.Workload", "io.github.izakyl.folkways.core.resident.api.Resident", "io.github.izakyl.folkways.core.effect.Effects", "net.minecraft.world.Container", "net.minecraft.world.entity.Mob", "net.minecraft.world.item.ItemStack", "net.minecraft.util.RandomSource"], body: `
var level = ctx.server().overworld(); var args = Args.of(ctx);
var colony = ColonyGround.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
var first = (ResidentEntity)level.getEntity(UUID.fromString(args.string("first")));
var second = (ResidentEntity)level.getEntity(UUID.fromString(args.string("second")));
first.clearDoing(); second.clearDoing(); first.setNoAi(true); second.setNoAi(true);
var livingClass = Class.forName("io.github.izakyl.folkways.vanilla.person.living.LivingPresence");
var living = colony.service(io.github.izakyl.folkways.vanilla.person.living.LivingContent.ID, livingClass).orElseThrow();
var conversations = Class.forName("io.github.izakyl.folkways.vanilla.person.living.Conversations");
var field = livingClass.getDeclaredField("conversations"); field.setAccessible(true); var scheduler = field.get(living);
var clear = conversations.getDeclaredMethod("clear"); clear.setAccessible(true); clear.invoke(scheduler);
var check = conversations.getDeclaredMethod("check", io.github.izakyl.folkways.core.colony.api.ColonyView.class, ResidentEntity.class);
check.setAccessible(true);
double chance = 0.0075 * first.traitWeight("chat");
if (chance <= 0) throw new IllegalStateException("conversation fixture has no positive chat weight");
long seed = 0;
while (RandomSource.create(seed).nextDouble() >= chance) seed++;
level.getRandom().setSeed(seed);
check.invoke(scheduler, colony.view(level), first);
return true;
` }) });
export const LANGUAGE = defineTask<{ locale: string }, boolean>({ name: "folkways.talk.e2e.language", side: "client", source: javaTask({
  imports: ["net.minecraft.client.Minecraft"], body: `
var mc = Minecraft.getInstance(); var locale = Args.of(ctx).string("locale");
mc.getLanguageManager().setSelected(locale); mc.options.languageCode = locale; mc.reloadResourcePacks(); return true;
` }) });

function talkToggle(name: string, path: string, getter: string) {
  const spec = isForge() ? "net.minecraftforge.common.ForgeConfigSpec" : "net.neoforged.neoforge.common.ModConfigSpec";
  const update = target().loader === "fabric" ? `
var settings = TalkConfig.class.getSuperclass();
var builder = settings.getDeclaredField("BUILDER");
var option = settings.getDeclaredField("${path === "residentTalk" ? "RESIDENT_TALK" : "AI"}");
builder.setAccessible(true);
option.setAccessible(true);
var config = (ConfigBuilder) builder.get(null);
config.save((java.util.function.Supplier<Boolean>) option.get(null), enabled);
` : `
${spec}.BooleanValue value = TalkConfig.SPEC.getValues().get("${path}");
value.set(enabled);
`;
  return defineTask<{ enabled: boolean }, boolean>({
    name,
    side: "client",
    source: javaTask({
      imports: ["io.github.izakyl.folkways.talk.TalkConfig", "io.github.izakyl.folkways.core.base.ConfigBuilder"],
      body: `
boolean enabled = Args.of(ctx).flag("enabled", true);
${update}
return TalkConfig.${getter}();
`,
    }),
  });
}

export const ENABLE = talkToggle("folkways.talk.e2e.enabled", "residentTalk", "residentTalk");
export const AI_ENABLE = talkToggle("folkways.talk.e2e.ai-enabled", "generateWithAi", "ai");
