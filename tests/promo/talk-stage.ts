import { mkdirSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { camera, defineTask, input, javaTask, screen, tick, world, type MinecraftClient, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import { cameraLookingAt } from "@izakyl/blockwright-minecraft/internal";
import { waitForGroundedPlayer, type Vec } from "../shared/colony/colony-founding";
import { commandPos, frames, safeAction, tryCommand } from "../shared/harness/bw-helpers";
import { outAbs } from "../shared/harness/out-paths";
import { startProvider, type Provider } from "./assistant-provider";
import { setVitals } from "./cookery-scene";
import { foundPromoColonyFast, licenseCrewFast } from "./fast-setup";
import { cinematicWorld, hideHud, hudShown, launchPromoPair, sleepMs, type PromoPair } from "./promo-kit";

// The resident life promo's stage: Resident Talk on a Chinese client whose LLM profile is made on camera, a colony of
// residents, those round the opening's campfire held at their leisure and every other one put to real colony work on
// its own little set: a trade licensed, the tools of it in its pack and a facility to work, so the colony's own planner
// sends it to the work and the work changes the world. Talk is started through the same Residents.chatStarted hook the
// colony uses, several conversations at once, so every line on screen comes back from the model.
//
// The model is DeepSeek, reached through the promo loopback (assistant-provider.ts): the game only ever holds a
// placeholder key, and the real key stays in this process. With tests/promo/assistant/talk.json present the loopback
// replays it instead (FOLKWAYS_PROMO_ASSISTANT=live asks DeepSeek again), each request answered with the turn recorded
// for the same residents.

export const TALK_CONFIG = "blockwright.toml#promo-talk";
export const K = "kaleidoscope_cookery:";
export const WINE_FOX = "touhou_little_maid:maid/geckolib/winefox";

export type Stage = {
  pair: PromoPair; server: MinecraftServer; client: MinecraftClient; player: string; provider: Provider;
  o: Vec; at: (x: number, z: number, y?: number) => Vec;
  set: (p: Vec, block: string) => Promise<unknown>;
  fill: (a: Vec, b: Vec, block: string) => Promise<unknown>;
};

// Talk waits for the model as long as it may, shows nothing but what the model wrote, and may ask again at once.
const TALK_CLIENT_CONFIG = `residentTalk = true
generateWithAi = true
maxConcurrentRequests = 8
dailyRequestCap = 1000
fallbackToTemplates = false
generationWaitSeconds = 30
`;

export async function openStage(scope: string): Promise<Stage> {
  const provider = await startProvider("talk");
  const dir = outAbs("promo", "keep", "talk-seed");
  mkdirSync(dir, { recursive: true });
  writeFileSync(join(dir, "folkways_talk-client.toml"), TALK_CLIENT_CONFIG);
  const pair = await launchPromoPair(scope, {
    config: TALK_CONFIG,
    files: { client: { "config/folkways_talk-client.toml": join(dir, "folkways_talk-client.toml") } },
  });
  const { server, client } = pair;
  const grounded = await waitForGroundedPlayer(server);
  const player = grounded.name;
  await world.command(server, `op ${player}`);
  await cinematicWorld(server);
  for (const command of ["gamerule doMobSpawning false", "gamerule doDaylightCycle false", "gamerule doWeatherCycle false",
    "time set 3500", "weather clear", "gamerule sendCommandFeedback false", "gamerule showDeathMessages false"]) {
    await tryCommand(server, command);
  }
  await tryCommand(server, `effect give ${player} minecraft:invisibility infinite 0 true`);
  await client.run(CLIENT_SETUP, {});
  const o = { x: Math.round(grounded.pos.x), y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) };
  const at = (x: number, z: number, y = 0): Vec => ({ x: o.x + x, y: o.y + y, z: o.z + z });
  const set = (p: Vec, block: string) => world.command(server, `setblock ${commandPos(p)} ${block}`);
  const fill = (a: Vec, b: Vec, block: string) => tryCommand(server, `fill ${commandPos(a)} ${commandPos(b)} ${block}`);
  return { pair, server, client, player, provider, o, at, set, fill };
}

/** A colony of `looks.length` residents with no trade, each wearing the look asked; beds and rations far behind the sets,
 * and the stores and stations named in `held` taken in as members. */
export async function castColony(stage: Stage, looks: string[], dorm: Vec, held: Vec[] = []) {
  const { server, player, o } = stage;
  const members: Vec[] = [...held];
  for (let i = 0; i < looks.length; i++) {
    const foot = { ...dorm, x: dorm.x + i * 2 };
    await stage.set(foot, "minecraft:white_bed[part=foot,facing=north]");
    await stage.set({ ...foot, z: foot.z - 1 }, "minecraft:white_bed[part=head,facing=north]");
    members.push(foot);
  }
  const rations = { ...dorm, x: dorm.x - 2 };
  await stage.set(rations, `minecraft:chest[facing=north]{Items:[{Slot:0b,id:"minecraft:cooked_beef",count:64},{Slot:1b,id:"minecraft:bread",count:64}]}`);
  members.push(rations);
  await world.command(server, `tp ${player} ${dorm.x + 0.5} ${o.y} ${dorm.z + 3.5}`);
  await world.command(server, `item replace entity ${player} weapon.mainhand with folkways_core:colony_book`);
  await tick.sprint(server, 10);
  const founded = await foundPromoColonyFast(server, player, members);
  await world.command(server, `item replace entity ${player} weapon.mainhand with minecraft:air`);
  // Held into the colony as the motions review film holds its fishers: admission's waiting list takes too long.
  const residents: string[] = (await server.run(ENLIST, { colony: founded.colony_id, looks,
    x: dorm.x + 0.5, y: dorm.y, z: dorm.z + 3.5 })).residents;
  if (residents.length !== looks.length) throw new Error(`Expected ${looks.length} residents, found ${residents.length}`);
  await licenseCrewFast(server, residents.map(uuid => ({ uuid, trades: [] })));
  for (const uuid of residents) await world.command(server, `data merge entity ${uuid} {Invulnerable:1b}`);
  await setVitals(server, founded.colony_id, residents.map(uuid => ({ uuid, food: 20, tired: 0 })));
  return { colony: founded.colony_id, residents };
}

/** What a pinned resident at the campfire leaves behind, on the beat of its motion: every `every` ticks from `offset`
 * after the opening starts its leisure, a bite taken out of a cake, an emptied bottle set down or food laid on the fire. */
export type Beat = {
  kind: "bite" | "drink" | "roast";
  every: number; offset?: number; cells?: Vec[]; items?: string[]; strikes?: number;
};

/** What one resident round the campfire is held at: where and facing which way, the Doing and leisure motion, the item
 * in hand, the animal beside it and what its leisure leaves behind. */
export type Pin = {
  uuid: string; look: string; x: number; y: number; z: number; yaw: number;
  doing?: string; about?: string; leisure?: string; leisureIndex?: number; held?: string;
  beats?: Beat[];
  animal?: { type: string; at: Vec; sitting?: boolean };
};

const cell = (p: Vec) => [p.x, p.y, p.z];

export async function pinResidents(server: MinecraftServer, pins: Pin[]) {
  await server.run(GATE, {});
  return server.run(PIN, { pins: pins.map(pin => ({ doing: "", about: "", leisure: "", leisureIndex: 0, held: "", ...pin,
    beats: (pin.beats ?? []).map(beat => ({ offset: 0, strikes: 0, ...beat, items: (beat.items ?? []).join(","),
      cells: (beat.cells ?? []).map(cell) })),
    animal: pin.animal ? { type: pin.animal.type, at: cell(pin.animal.at), sitting: pin.animal.sitting ?? false } : null })) });
}

/** Starts the beats of the pinned residents named, from this tick; every other pin's beats stop. */
export async function startWork(server: MinecraftServer, on: string[], off: string[]) {
  return server.run(ACTIVATE, { on, off: off.filter(one => !on.includes(one)) });
}

/** Talk started through the colony's own hook: a monologue when `trigger` names a mood reason, else a dialogue. Only
 * talk started here reaches the listeners: the colony's own conversations and remarks are held back for the take. */
export async function startTalk(server: MinecraftServer, colony: string, first: string, second: string,
  trigger?: { key: string; amount: number }, interaction = "") {
  return server.run(TALK, { colony, first, second, key: trigger?.key ?? "", amount: trigger?.amount ?? 0, interaction });
}

export type StageTopic = {
  kind: string; content: string; count: number; age: number; entity?: boolean;
};

export async function recordStageTopics(server: MinecraftServer, colony: string, at: Vec, place: string,
  topics: StageTopic[], participants: string[]) {
  for (const topic of topics) {
    await server.run(RECORD_TOPIC, { colony, ...at, place, participants, ...topic, entity: topic.entity ?? false });
  }
}

const RECORD_TOPIC = defineTask<StageTopic & Vec & { colony: string; place: string; participants: string[] }, any>({
  name: "folkways.promo.talk.record_topic", side: "server", timeoutMs: 20_000,
  source: javaTask({
    imports: ["net.minecraft.server.MinecraftServer", "net.minecraft.core.BlockPos",
      "net.minecraft.resources.ResourceLocation", "net.minecraft.network.chat.Component",
      "io.github.izakyl.folkways.core.colony.api.Colonies", "io.github.izakyl.folkways.core.colony.api.ColonyTopics",
      "io.github.izakyl.folkways.core.world.api.WorldPos"],
    body: `
var a = Args.of(ctx);
var server = (MinecraftServer) ctx.server();
var level = server.overworld();
var colony = Colonies.of(server, UUID.fromString(a.string("colony"))).orElseThrow();
var at = WorldPos.of(level, BlockPos.containing(a.number("x"), a.number("y"), a.number("z")));
var participants = new HashSet<UUID>();
for (var id : a.strings("participants")) participants.add(UUID.fromString(id));
var type = a.flag("entity", false) ? ColonyTopics.ContentType.ENTITY : ColonyTopics.ContentType.ITEM;
ColonyTopics.record(colony, new ColonyTopics.Topic(ResourceLocation.parse("folkways_vanilla:" + a.string("kind")),
    new ColonyTopics.Content(type, ResourceLocation.parse(a.string("content")), a.integer("count")), at,
    Optional.empty(), Optional.of(Component.literal(a.string("place"))), level.getGameTime() - a.integer("age"),
    participants, 1));
return Map.of("recorded", true);
`,
  }),
});

export type Exchange = { session: string; first: string; second: string; attempted: boolean; pending: boolean; discarded: boolean;
  lines: Array<{ speaker: string; text: string }> | null; lineStart: number; now: number };

/** Every talk packet the client received since the tap went in, with what the camera made of its speaker then. */
export async function heard(client: MinecraftClient): Promise<Array<Record<string, unknown>>> {
  return client.run(HEARD, {});
}

export async function exchanges(client: MinecraftClient): Promise<Exchange[]> {
  return client.run(EXCHANGES, {});
}

/** Grounds resting NoAI residents on the client, as the server has them: Touhou Little Maid rigs read onGround. */
export async function ground(client: MinecraftClient) {
  await safeAction(() => client.run(GROUND, {}));
}

export type Pose = { eye: Vec; target: Vec; fov: number };

/** The free camera at a pose; the invisible player stands just behind it, near the set but out of the picture. */
export async function frame(stage: Stage, pose: Pose) {
  const dx = pose.eye.x - pose.target.x, dz = pose.eye.z - pose.target.z, d = Math.hypot(dx, dz) || 1;
  const at = { x: pose.eye.x + dx / d * 4, y: pose.eye.y + 1, z: pose.eye.z + dz / d * 4 };
  await world.command(stage.server, `tp ${stage.player} ${at.x.toFixed(2)} ${at.y.toFixed(2)} ${at.z.toFixed(2)}`);
  await camera.set(stage.client, { position: pose.eye, ...cameraLookingAt(pose.eye, pose.target), fov: pose.fov });
  if (hudShown(stage.client)) await hideHud(stage.client);
  await frames(stage.client, 20);
}

/** A slow push from one pose to another over `ms`, held at its end. */
export async function drift(stage: Stage, from: Pose, to: Pose, ms: number) {
  await camera.fly(stage.client, { poses: [
    { position: from.eye, ...cameraLookingAt(from.eye, from.target), fov: from.fov },
    { position: to.eye, ...cameraLookingAt(to.eye, to.target), fov: to.fov },
  ], durationMs: ms });
}

// --- the profile set up on camera -----------------------------------------------------------------------------------

let pointer = { x: 480, y: 400 };

/** Slides the pointer to a GUI point, so the button under it lights before it is pressed. */
export async function glide(client: MinecraftClient, to: { x: number; y: number }, ms = 450) {
  const steps = Math.max(2, Math.round(ms / 16));
  const from = pointer;
  for (let i = 1; i <= steps; i++) {
    const t = i / steps, e = t * t * (3 - 2 * t);
    await safeAction(() => input.move(client, { x: from.x + (to.x - from.x) * e, y: from.y + (to.y - from.y) * e }));
    await sleepMs(14);
  }
  pointer = to;
}

async function widget(client: MinecraftClient, selector: screen.WidgetSelector) {
  const found = await screen.waitForWidget(client, selector, { timeoutMs: 10_000 });
  if (!found) throw new Error(`No widget ${JSON.stringify(selector)} on ${JSON.stringify(await screen.current(client))}`);
  return found;
}

/** Moves to a widget and clicks it, as a player would. */
export async function press(client: MinecraftClient, selector: screen.WidgetSelector, pause = 350) {
  const found = await widget(client, selector);
  await glide(client, { x: found.x + found.width / 2, y: found.y + found.height / 2 });
  await sleepMs(pause);
  await screen.clickWidget(client, selector);
  await sleepMs(250);
}

/** Clicks a text field and types into it a few characters at a time. */
export async function typeInto(client: MinecraftClient, selector: screen.WidgetSelector, text: string, step = 2) {
  await press(client, selector, 250);
  const chars = [...text];
  for (let i = 0; i < chars.length; i += step) {
    await safeAction(() => input.key(client, { text: chars.slice(i, i + step).join("") }));
    await sleepMs(60);
  }
  await sleepMs(300);
}

export async function openTalkSettings(client: MinecraftClient) {
  await client.run(OPEN_SETTINGS, {});
  await screen.waitFor(client, "TalkSettingsScreen", { timeoutMs: 10_000 });
}

export async function routeToLoopback(client: MinecraftClient, provider: Provider) {
  return client.run(ROUTE, { url: `http://127.0.0.1:${provider.port}` });
}

export function sceneCommands(stage: Stage) {
  return { at: stage.at, set: stage.set, fill: stage.fill };
}

// --- tasks ------------------------------------------------------------------------------------------------------------

const CLIENT_SETUP = defineTask<Record<string, never>, any>({
  name: "folkways.promo.talk.client", side: "client", timeoutMs: 20_000,
  source: javaTask({
    imports: ["net.minecraft.client.Minecraft", "net.minecraft.client.tutorial.TutorialSteps"],
    body: `
var mc = Minecraft.getInstance();
mc.options.tutorialStep = TutorialSteps.NONE;
mc.getTutorial().setStep(TutorialSteps.NONE);
mc.getToasts().clear();
return Map.of("lang", mc.options.languageCode);
`,
  }),
});

const OPEN_SETTINGS = defineTask<Record<string, never>, any>({
  name: "folkways.promo.talk.open-settings", side: "client", timeoutMs: 20_000,
  source: javaTask({
    imports: ["net.minecraft.client.Minecraft", "net.neoforged.fml.ModList",
      "net.neoforged.neoforge.client.gui.IConfigScreenFactory"],
    body: `
var mc = Minecraft.getInstance();
var container = ModList.get().getModContainerById("folkways_talk").orElseThrow();
var factory = container.getCustomExtension(IConfigScreenFactory.class).orElseThrow();
mc.setScreen(factory.createScreen(container, null));
return Map.of("screen", mc.screen.getClass().getName());
`,
  }),
});

const ROUTE = defineTask<{ url: string }, any>({
  name: "folkways.promo.talk.route", side: "client", timeoutMs: 20_000,
  source: javaTask({
    imports: ["io.github.izakyl.jpi.mc.JpiMini"],
    body: `
var store = JpiMini.profiles();
var chosen = store.selected("folkways_talk").orElseThrow(() -> new IllegalStateException("No profile chosen for talk"));
store.put(chosen.withBaseUrl(Args.of(ctx).string("url")));
store.putApiKey(chosen.id(), "promo-loopback");
var now = store.selected("folkways_talk").orElseThrow();
return Map.of("id", now.id(), "provider", now.provider(), "model", now.model(), "name", now.name(),
    "usable", now.usable());
`,
  }),
});

const IMPORTS = [
  "net.minecraft.server.MinecraftServer", "net.minecraft.server.level.ServerLevel",
  "net.minecraft.core.BlockPos", "net.minecraft.resources.ResourceLocation", "net.minecraft.resources.ResourceKey",
  "net.minecraft.world.entity.EntityType", "net.minecraft.world.item.ItemStack", "net.minecraft.world.item.Items",
  "net.minecraft.world.phys.AABB", "net.minecraft.world.phys.Vec3", "net.minecraft.nbt.CompoundTag", "net.minecraft.nbt.ListTag",
  "net.minecraft.core.registries.BuiltInRegistries", "net.minecraft.core.particles.ParticleTypes",
  "net.minecraft.core.particles.BlockParticleOption", "net.minecraft.core.particles.ItemParticleOption",
  "net.minecraft.sounds.SoundEvents", "net.minecraft.sounds.SoundSource",
  "net.minecraft.world.entity.item.ItemEntity",
  "net.minecraft.world.level.block.entity.CampfireBlockEntity", "net.minecraft.world.level.block.state.properties.IntegerProperty",
  "net.neoforged.neoforge.common.NeoForge", "net.neoforged.neoforge.event.tick.ServerTickEvent",
  "io.github.izakyl.folkways.core.resident.api.Doing",
  "io.github.izakyl.folkways.core.resident.api.WorkGesture",
  "io.github.izakyl.folkways.vanilla.person.ResidentEntity",
  "io.github.izakyl.folkways.vanilla.person.look.ResidentLooks",
];

// What a pinned resident at the campfire leaves behind, beat by beat, through the blocks' own calls: a cake bitten
// down, an emptied bottle set down, food laid on the campfire. Every drop is kept where it lands for the shot.
const BEATS = `
static ItemStack stack(String id) { return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id))); }
static String item(CompoundTag beat, int n) {
    var all = beat.getString("items");
    if (all.isEmpty()) return "minecraft:stick";
    var items = all.split(",");
    return items[Math.floorMod(n, items.length)];
}
static void keep(ItemEntity drop) { drop.setPickUpDelay(32767); drop.setUnlimitedLifetime(); drop.addTag("folkways_promo_drop"); }
static void keepNear(ServerLevel level, AABB box) { for (var drop : level.getEntitiesOfClass(ItemEntity.class, box)) keep(drop); }
static void pop(ServerLevel level, double x, double y, double z, ItemStack stack, double vx, double vy, double vz) {
    var drop = new ItemEntity(level, x, y, z, stack, vx, vy, vz);
    keep(drop);
    level.addFreshEntity(drop);
}
static void beat(ServerLevel level, ResidentEntity body, CompoundTag pin, CompoundTag beat, int n) {
    var cells = beat.getLongArray("cells");
    switch (beat.getString("kind")) {
        case "bite" -> {
            for (long raw : cells) {
                var at = BlockPos.of(raw);
                var state = level.getBlockState(at);
                if (!(state.getBlock().getStateDefinition().getProperty("bites") instanceof IntegerProperty bites)) continue;
                int now = state.getValue(bites);
                int max = bites.getPossibleValues().stream().mapToInt(Integer::intValue).max().orElse(now);
                level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(state.getBlock().asItem())),
                    at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 10, 0.15, 0.1, 0.15, 0.05);
                level.playSound(null, body, SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, 0.8F, 1);
                if (now < max) level.setBlock(at, state.setValue(bites, now + 1), 3);
                else level.removeBlock(at, false);
                return;
            }
        }
        case "drink" -> {
            level.playSound(null, body, SoundEvents.HONEY_DRINK, SoundSource.NEUTRAL, 1, 1);
            if (n % 2 == 1 && cells.length > 0) {
                var at = BlockPos.of(cells[(n / 2) % cells.length]);
                pop(level, at.getX() + 0.5, at.getY() + 0.05, at.getZ() + 0.5, new ItemStack(Items.GLASS_BOTTLE), 0, 0.12, 0);
            }
        }
        case "roast" -> {
            if (cells.length == 0) return;
            var at = BlockPos.of(cells[0]);
            if (level.getBlockEntity(at) instanceof CampfireBlockEntity fire) {
                fire.placeFood(body, stack(item(beat, n)), Math.max(40, beat.getInt("strikes")));
                level.playSound(null, at, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS, 1, 1);
            }
            keepNear(level, new AABB(at).inflate(3));
        }
        default -> { }
    }
}
`;

// One listener for the whole take: every pinned resident is put back where it stands, at what it does, every tick,
// and once its scene starts the work, the work's results follow on its beats.
const PIN = defineTask<{ pins: any[] }, any>({
  name: "folkways.promo.talk.pin", side: "server", timeoutMs: 30_000,
  source: javaTask({ imports: IMPORTS, members: BEATS + `
static void face(ResidentEntity body, float yaw) {
    body.setYRot(yaw); body.setYHeadRot(yaw); body.setYBodyRot(yaw); body.setXRot(0);
}
static void hold(ServerLevel level, ResidentEntity body) {
    var pin = body.getPersistentData().getCompound("folkways_promo:pin");
    body.setNoAi(true);
    body.setDeltaMovement(Vec3.ZERO);
    double x = pin.getDouble("x"), y = pin.getDouble("y"), z = pin.getDouble("z");
    if (body.distanceToSqr(x, y, z) > 0.0025) body.teleportTo(x, y, z);
    body.setOnGround(true);
    float yaw = pin.getFloat("yaw");
    if (Math.abs(body.getYRot() - yaw) > 0.5F || Math.abs(body.getYHeadRot() - yaw) > 0.5F) face(body, yaw);
    String doing = pin.getString("doing"), about = pin.getString("about");
    String now = body.doing().map(d -> d.what().toString()).orElse("");
    if (!doing.equals(now)) {
        if (doing.isEmpty()) body.clearDoing();
        else {
            var open = Doing.open(ResourceLocation.parse(doing));
            if (!about.isEmpty()) open = open.about(Optional.of(about));
            body.setDoing(open);
        }
    }
    String leisure = pin.getString("leisure");
    if (!leisure.equals(body.leisureMotion())) body.leisureMotion(leisure, pin.getInt("leisureIndex"));
    String held = pin.getString("held");
    if (!held.isEmpty() && !BuiltInRegistries.ITEM.getKey(body.getMainHandItem().getItem()).toString().equals(held)) {
        body.presentHeldItem(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(held))));
    }
    if (pin.contains("start")) {
        long t = level.getGameTime() - pin.getLong("start");
        for (var raw : pin.getList("beats", 10)) {
            var beat = (CompoundTag) raw;
            long since = t - beat.getInt("offset");
            int every = Math.max(1, beat.getInt("every"));
            if (since >= 0 && since % every == 0) beat(level, body, pin, beat, (int) (since / every));
        }
    }
}
static long[] cells(Object raw) {
    var list = raw instanceof List<?> l ? l : List.of();
    var out = new long[list.size()];
    for (int i = 0; i < out.length; i++) {
        var c = (List<?>) list.get(i);
        out[i] = new BlockPos(((Number) c.get(0)).intValue(), ((Number) c.get(1)).intValue(), ((Number) c.get(2)).intValue()).asLong();
    }
    return out;
}
`, body: `
var server = (MinecraftServer) ctx.server();
var level = server.overworld();
var ids = new ArrayList<UUID>();
var out = new ArrayList<Map<String, Object>>();
for (var raw : Args.of(ctx).list("pins")) {
    var a = Args.of((Map) raw, "pin");
    var uuid = UUID.fromString(a.string("uuid"));
    if (!(level.getEntity(uuid) instanceof ResidentEntity body)) throw new IllegalStateException("Missing resident " + uuid);
    var look = ResourceLocation.parse(a.string("look"));
    if (!ResidentLooks.pool(level.registryAccess()).containsKey(look)) throw new IllegalStateException("Look missing: " + look);
    body.setLookId(ResourceKey.create(ResidentLooks.REGISTRY, look));
    body.getNavigation().stop();
    body.clearHandPresentation();
    body.workGesture(WorkGesture.NONE);
    body.setCanPickUpLoot(false);
    for (int i = 0; i < body.pack().getContainerSize(); i++) body.pack().setItem(i, ItemStack.EMPTY);
    var pin = new CompoundTag();
    pin.putDouble("x", a.number("x")); pin.putDouble("y", a.number("y")); pin.putDouble("z", a.number("z"));
    pin.putFloat("yaw", (float) a.number("yaw"));
    pin.putString("doing", a.string("doing")); pin.putString("about", a.string("about"));
    pin.putString("leisure", a.string("leisure")); pin.putInt("leisureIndex", (int) a.integer("leisureIndex"));
    pin.putString("held", a.string("held"));
    var raws = (Map) raw;
    var beats = new ListTag();
    if (raws.get("beats") instanceof List<?> list) for (var one : list) {
        var b = (Map) one;
        var tag = new CompoundTag();
        tag.putString("kind", String.valueOf(b.get("kind")));
        tag.putInt("every", ((Number) b.get("every")).intValue());
        tag.putInt("offset", ((Number) b.get("offset")).intValue());
        tag.putInt("strikes", ((Number) b.get("strikes")).intValue());
        tag.putString("items", String.valueOf(b.get("items")));
        tag.putLongArray("cells", cells(b.get("cells")));
        beats.add(tag);
    }
    pin.put("beats", beats);
    if (raws.get("animal") instanceof Map m) {
        var beast = Args.of(m, "animal");
        var w = beast.list("at");
        var animal = (net.minecraft.world.entity.Mob) BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(beast.string("type"))).create(level);
        double wx = ((Number) w.get(0)).doubleValue(), wy = ((Number) w.get(1)).doubleValue(), wz = ((Number) w.get(2)).doubleValue();
        float toward = (float) Math.toDegrees(Math.atan2(-(a.number("x") - wx), a.number("z") - wz));
        animal.moveTo(wx, wy, wz, toward, 0);
        animal.setYHeadRot(toward); animal.setYBodyRot(toward);
        animal.setNoAi(true); animal.setInvulnerable(true); animal.setPersistenceRequired();
        if (m.get("sitting") instanceof Boolean sit && sit && animal instanceof net.minecraft.world.entity.TamableAnimal tame) tame.setInSittingPose(true);
        animal.addTag("folkways_promo_prop");
        level.addFreshEntity(animal);
    }
    body.getPersistentData().put("folkways_promo:pin", pin);
    body.teleportTo(a.number("x"), a.number("y"), a.number("z"));
    hold(level, body);
    ids.add(uuid);
    out.add(Map.of("uuid", uuid.toString(), "look", body.lookId().map(k -> k.location().toString()).orElse(""),
        "name", body.getDisplayName().getString()));
}
NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
    for (var id : ids) {
        if (level.getEntity(id) instanceof ResidentEntity body && !body.isRemoved()
                && body.getPersistentData().contains("folkways_promo:pin")) hold(level, body);
    }
});
return out;
` }),
});

const ACTIVATE = defineTask<{ on: string[]; off: string[] }, any>({
  name: "folkways.promo.talk.activate", side: "server", timeoutMs: 30_000,
  source: javaTask({ imports: IMPORTS, body: `
var a = Args.of(ctx);
var level = ((MinecraftServer) ctx.server()).overworld();
var out = new ArrayList<String>();
for (var id : a.strings("off")) {
    if (level.getEntity(UUID.fromString(id)) instanceof ResidentEntity body) {
        body.getPersistentData().getCompound("folkways_promo:pin").remove("start");
    }
}
for (var id : a.strings("on")) {
    if (!(level.getEntity(UUID.fromString(id)) instanceof ResidentEntity body)) continue;
    var pin = body.getPersistentData().getCompound("folkways_promo:pin");
    // The first beat falls on the tick after this one.
    pin.putLong("start", level.getGameTime() + 1);
    out.add(id);
}
return Map.of("on", out, "at", level.getGameTime());
` }),
});

// Talk reaches its listeners only while a TALK task holds the gate open: the colony's own conversations and mood
// remarks would otherwise ask the model for lines no shot is waiting for.
const GATE = defineTask<Record<string, never>, any>({
  name: "folkways.promo.talk.gate", side: "server", timeoutMs: 20_000,
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.api.read.Residents"],
    body: `
if (System.getProperties().containsKey("folkways.promo.talk.gated")) return Map.of("gated", true);
var field = Residents.class.getDeclaredField("LISTENERS");
field.setAccessible(true);
@SuppressWarnings("unchecked")
var listeners = (List<java.util.function.Consumer<Residents.Chat>>) field.get(null);
var wrapped = new ArrayList<java.util.function.Consumer<Residents.Chat>>();
for (var inner : listeners) wrapped.add(chat -> {
    if (Boolean.TRUE.equals(System.getProperties().get("folkways.promo.talk.open"))) inner.accept(chat);
});
listeners.clear();
listeners.addAll(wrapped);
System.getProperties().put("folkways.promo.talk.gated", Boolean.TRUE);
return Map.of("gated", wrapped.size());
`,
  }),
});

const ENLIST = defineTask<{ colony: string; looks: string[]; x: number; y: number; z: number }, { residents: string[] }>({
  name: "folkways.promo.talk.enlist", side: "server", timeoutMs: 30_000,
  source: javaTask({
    imports: ["net.minecraft.server.MinecraftServer", "net.minecraft.resources.ResourceLocation",
      "net.minecraft.resources.ResourceKey", "net.minecraft.world.phys.Vec3",
      "io.github.izakyl.folkways.core.colony.api.Colonies", "io.github.izakyl.folkways.core.colony.api.Claimed",
      "io.github.izakyl.folkways.vanilla.person.PersonBody", "io.github.izakyl.folkways.vanilla.person.PersonContent",
      "io.github.izakyl.folkways.vanilla.person.look.ResidentLooks"],
    body: `
var a = Args.of(ctx);
var server = (MinecraftServer) ctx.server();
var level = server.overworld();
var colony = Colonies.of(server, UUID.fromString(a.string("colony"))).orElseThrow();
var out = new ArrayList<String>();
int i = 0;
for (var look : a.strings("looks")) {
    var body = PersonBody.RESIDENT.get().create(level);
    body.setLookId(ResourceKey.create(ResidentLooks.REGISTRY, ResourceLocation.parse(look)));
    body.setPersistenceRequired();
    body.moveTo(new Vec3(a.number("x") + (i++) * 1.5, a.number("y"), a.number("z")), 180, 0);
    body.foodLevel(20);
    level.addFreshEntity(body);
    colony.hold(PersonContent.ID, Claimed.Entity.of(body)).orElseThrow();
    out.add(body.getUUID().toString());
}
return Map.of("residents", out);
`,
  }),
});

const TALK = defineTask<Record<string, any>, any>({
  name: "folkways.promo.talk.start", side: "server", timeoutMs: 20_000,
  source: javaTask({
    imports: ["net.minecraft.server.MinecraftServer", "io.github.izakyl.folkways.core.colony.api.Colonies",
      "io.github.izakyl.folkways.core.front.api.read.Residents"],
    body: `
var a = Args.of(ctx);
var server = (MinecraftServer) ctx.server();
var level = server.overworld();
var colony = Colonies.of(server, UUID.fromString(a.string("colony"))).orElseThrow();
String key = a.string("key");
Optional<Residents.Reason> trigger = key.isEmpty() ? Optional.empty()
    : Optional.of(new Residents.Reason(key, (int) a.integer("amount")));
var first = UUID.fromString(a.string("first"));
var second = UUID.fromString(a.string("second"));
System.getProperties().put("folkways.promo.talk.open", Boolean.TRUE);
try {
    Residents.chatStarted(new Residents.Chat(level, colony, first, second, level.getGameTime() + 400, trigger, a.string("interaction")));
} finally {
    System.getProperties().remove("folkways.promo.talk.open");
}
// What the send saw, for a talk that never reaches the client.
var source = Residents.source(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "living"));
var entity = level.getEntity(first);
var near = new ArrayList<String>();
if (entity != null) for (var player : level.players()) near.add(player.getName().getString() + "@" + Math.round(Math.sqrt(player.distanceToSqr(entity))));
var watching = new ArrayList<String>();
if (entity != null) for (var player : level.getChunkSource().chunkMap.getPlayersWatching(entity)) watching.add(player.getName().getString());
return Map.of("at", level.getGameTime(), "entity", entity != null, "watching", watching,
    "snapshot", source.map(s -> s.snapshot(level, colony, first).isPresent()).orElse(false),
    "players", near);
`,
  }),
});

const EXCHANGES = defineTask<Record<string, never>, Exchange[]>({
  name: "folkways.promo.talk.exchanges", side: "client", timeoutMs: 20_000,
  source: javaTask({
    imports: ["net.minecraft.client.Minecraft"],
    members: `
static Object call(Object target, String name) throws Exception {
    var method = target.getClass().getDeclaredMethod(name);
    method.setAccessible(true);
    return method.invoke(target);
}
`,
    body: `
var mc = Minecraft.getInstance();
var out = new ArrayList<Map<String, Object>>();
var type = io.github.izakyl.folkways.talk.client.TalkClient.class;
var field = type.getDeclaredField("EXCHANGES");
field.setAccessible(true);
for (var exchange : new ArrayList<>((List<?>) field.get(null))) {
    var row = new LinkedHashMap<String, Object>();
    var kind = exchange.getClass();
    java.util.function.Function<String, Object> read = name -> {
        try { var f = kind.getDeclaredField(name); f.setAccessible(true); return f.get(exchange); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    };
    var packet = read.apply("packet");
    var first = call(packet, "first");
    var second = call(packet, "second");
    row.put("session", String.valueOf(call(packet, "session")));
    row.put("first", String.valueOf(call(first, "id")));
    row.put("second", String.valueOf(call(second, "id")));
    row.put("attempted", read.apply("attempted"));
    row.put("pending", read.apply("request") != null);
    row.put("discarded", read.apply("discarded"));
    row.put("lineStart", read.apply("lineStart"));
    row.put("now", mc.level == null ? -1L : mc.level.getGameTime());
    var generated = (List<?>) read.apply("generated");
    if (generated == null) row.put("lines", null);
    else {
        var lines = new ArrayList<Map<String, Object>>();
        for (var line : generated) lines.add(Map.of(
            "speaker", String.valueOf(call(line, "speaker")),
            "text", String.valueOf(call(line, "text"))));
        row.put("lines", lines);
    }
    out.add(row);
}
return out;
`,
  }),
});

const HEARD = defineTask<Record<string, never>, Array<Record<string, unknown>>>({
  name: "folkways.promo.talk.heard", side: "client", timeoutMs: 20_000,
  source: javaTask({
    imports: ["net.minecraft.client.Minecraft", "io.github.izakyl.folkways.talk.TalkNetwork", "io.github.izakyl.folkways.talk.TalkPacket"],
    body: `
var props = System.getProperties();
@SuppressWarnings("unchecked")
var log = (List<Map<String, Object>>) props.get("folkways.promo.talk.heard");
if (log == null) {
    var field = TalkNetwork.class.getDeclaredField("receiver");
    field.setAccessible(true);
    @SuppressWarnings("unchecked")
    var inner = (java.util.function.Consumer<TalkPacket>) field.get(null);
    var made = Collections.synchronizedList(new ArrayList<Map<String, Object>>());
    props.put("folkways.promo.talk.heard", made);
    TalkNetwork.receiver(packet -> {
        var mc = Minecraft.getInstance();
        var row = new LinkedHashMap<String, Object>();
        row.put("speaker", String.valueOf(packet.first().id()));
        row.put("tick", mc.level == null ? -1L : mc.level.getGameTime());
        var entity = mc.level == null ? null : mc.level.getEntity(packet.first().entityId());
        row.put("entity", entity != null);
        if (entity != null) row.put("cameraDistance", Math.sqrt(entity.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition())));
        if (entity != null) {
            var cam = mc.gameRenderer.getMainCamera();
            var to = entity.position().subtract(cam.getPosition()).normalize();
            var look = new net.minecraft.world.phys.Vec3(cam.getLookVector());
            row.put("facing", Math.round(to.dot(look) * 100) / 100.0);
            row.put("camera", cam.getPosition().toString());
        }
        row.put("member", packet.first().snapshot().isPresent());
        try {
            row.put("ai", io.github.izakyl.folkways.talk.TalkConfig.ai());
            var models = Class.forName("io.github.izakyl.folkways.talk.client.TalkModels");
            var selected = models.getDeclaredMethod("selected");
            selected.setAccessible(true);
            row.put("profile", ((Optional<?>) selected.invoke(null)).isPresent());
            var generator = Class.forName("io.github.izakyl.folkways.talk.client.TalkGenerator");
            var active = generator.getDeclaredField("ACTIVE");
            active.setAccessible(true);
            row.put("active", ((java.util.Collection<?>) active.get(null)).size());
            var budgetField = generator.getDeclaredField("BUDGET");
            budgetField.setAccessible(true);
            var budget = budgetField.get(null);
            var busy = budget.getClass().getDeclaredField("active");
            busy.setAccessible(true);
            row.put("busy", busy.get(budget));
            var memory = Class.forName("io.github.izakyl.folkways.talk.client.TalkMemory");
            var usage = memory.getDeclaredField("usage");
            usage.setAccessible(true);
            var future = (java.util.concurrent.CompletableFuture<?>) usage.get(null);
            row.put("usage", future == null ? "unloaded" : future.isDone() ? String.valueOf(future.getNow(null)) : "loading");
        } catch (Exception failure) {
            row.put("stateError", String.valueOf(failure));
        }
        made.add(row);
        inner.accept(packet);
    });
    return new ArrayList<>();
}
synchronized (log) { return new ArrayList<>(log); }
`,
  }),
});

const GROUND = defineTask<Record<string, never>, number>({
  name: "folkways.promo.talk.ground", side: "client", timeoutMs: 20_000,
  source: javaTask({
    imports: ["net.minecraft.client.Minecraft", "io.github.izakyl.folkways.vanilla.person.ResidentEntity"],
    body: `
var mc = Minecraft.getInstance();
int n = 0;
if (mc.level != null) for (var e : mc.level.entitiesForRendering()) {
    if (e instanceof ResidentEntity r && r.isNoAi() && !r.isSleeping() && !r.isPassenger()) { r.setOnGround(true); n++; }
}
return n;
`,
  }),
});

/** Each resident of a work scene wearing its look, stood at its post and, while `park` holds, kept still there with its
 * AI off until its scene: no trade, an empty pack, nothing in hand. */
export async function dressCrew(server: MinecraftServer, crew: Array<{ uuid: string; look: string; at: Vec; yaw: number }>,
  park = true) {
  return server.run(DRESS, { crew: crew.map(one => ({ uuid: one.uuid, look: one.look, x: one.at.x, y: one.at.y, z: one.at.z,
    yaw: one.yaw })), park });
}

/** Sets a crew to work: stood back at its post when one is given, its pack filled with what its trade works with and its
 * AI back on; or, with `park`, kept still where it stands once its scene is over. */
export async function armCrew(server: MinecraftServer, crew: Array<{ uuid: string; at?: Vec; pack?: Array<[string, number]> }>,
  park = false) {
  return server.run(ARM, { park, crew: crew.map(one => ({ uuid: one.uuid, at: one.at ? cell(one.at) : [],
    pack: one.pack?.map(([id, count]) => ({ id, count })) ?? null })) });
}

export type ZoneSetting = { key: string; choice?: string; count?: number; flag?: boolean; items?: string[] };

/** Arms a resident as a guard, as a player sets one up: a loadout of a melee weapon and a full set of iron armour,
 * worn and carried, and a patrol route along `points` staffed by that loadout. The guard walks the route and, like any
 * patroller, goes for the monsters it sees. */
export async function postGuard(server: MinecraftServer, colony: string, guard: string, points: Vec[]) {
  return server.run(GUARD, { colony, guard, points: points.map(cell) });
}

/** What a resident wears and holds, slot by slot. */
export async function worn(server: MinecraftServer, resident: string) {
  return server.run(WORN, { resident });
}

const WORN = defineTask<Record<string, any>, any>({
  name: "folkways.promo.talk.worn", side: "server", timeoutMs: 10_000,
  source: javaTask({ imports: ["net.minecraft.server.MinecraftServer", "net.minecraft.world.entity.EquipmentSlot",
    "net.minecraft.world.entity.LivingEntity"], body: `
var a = Args.of(ctx);
var body = (LivingEntity) ((MinecraftServer) ctx.server()).overworld().getEntity(UUID.fromString(a.string("resident")));
var out = new LinkedHashMap<String, String>();
for (var slot : EquipmentSlot.values()) out.put(slot.getName(), body.getItemBySlot(slot).toString());
return out;
` }),
});

const GUARD = defineTask<Record<string, any>, any>({
  name: "folkways.promo.talk.guard", side: "server", timeoutMs: 30_000,
  source: javaTask({ imports: [
    "net.minecraft.server.MinecraftServer", "net.minecraft.core.BlockPos",
    "net.minecraft.world.entity.EquipmentSlot", "net.minecraft.world.item.ItemStack", "net.minecraft.world.item.Items",
    "net.neoforged.neoforge.common.Tags",
    "io.github.izakyl.folkways.core.colony.api.Colonies", "io.github.izakyl.folkways.core.colony.api.Claimed",
    "io.github.izakyl.folkways.core.item.api.ItemSpec", "io.github.izakyl.folkways.core.world.api.WorldPos",
    "io.github.izakyl.folkways.vanilla.combat.weapon.LoadoutProfile",
    "io.github.izakyl.folkways.vanilla.combat.weapon.LoadoutProfiles",
    "io.github.izakyl.folkways.vanilla.patrol.PatrolContent", "io.github.izakyl.folkways.vanilla.patrol.PatrolStaffing",
    "io.github.izakyl.folkways.vanilla.person.ResidentEntity",
  ], body: `
var a = Args.of(ctx);
var level = ((MinecraftServer) ctx.server()).overworld();
var colony = Colonies.of(ctx.server(), UUID.fromString(a.string("colony"))).orElseThrow();
var guard = (ResidentEntity) level.getEntity(UUID.fromString(a.string("guard")));
var profiles = LoadoutProfiles.of(colony);
var profile = profiles.create("Guard").id();
profiles.add(profile, LoadoutProfile.Entry.weapon(ItemSpec.of(Tags.Items.MELEE_WEAPON_TOOLS)));
var armour = new LinkedHashMap<EquipmentSlot, net.minecraft.world.item.Item>();
armour.put(EquipmentSlot.HEAD, Items.IRON_HELMET);
armour.put(EquipmentSlot.CHEST, Items.IRON_CHESTPLATE);
armour.put(EquipmentSlot.LEGS, Items.IRON_LEGGINGS);
armour.put(EquipmentSlot.FEET, Items.IRON_BOOTS);
for (var piece : armour.entrySet()) {
    profiles.add(profile, LoadoutProfile.Entry.armor(piece.getKey(), ItemSpec.of(piece.getValue())));
    guard.setItemSlot(piece.getKey(), new ItemStack(piece.getValue()));
}
guard.pack().insert(new ItemStack(Items.IRON_SWORD));
profiles.assign(List.of(guard.id()), Optional.of(profile));
var points = new ArrayList<WorldPos>();
for (var raw : a.list("points")) {
    var c = (List<?>) raw;
    points.add(WorldPos.of(level, new BlockPos(((Number) c.get(0)).intValue(), ((Number) c.get(1)).intValue(),
        ((Number) c.get(2)).intValue())));
}
var route = colony.hold(PatrolContent.BEAT, new Claimed.Line(points)).orElseThrow().id();
PatrolStaffing.of(colony).configure(level, route, Set.of(profile), 1);
return Map.of("profile", profile.toString(), "route", route.toString(),
    "worn", armour.keySet().stream().map(slot -> guard.getItemBySlot(slot).toString()).toList());
` }),
});

/** A zone drawn as a player draws one, over the box from `first` to `second`, with its settings and the residents who
 * may work it. */
export async function drawZone(server: MinecraftServer, colony: string, kind: string, first: Vec, second: Vec,
  settings: ZoneSetting[], operators: string[]) {
  return server.run(ZONE, { colony, kind, first: cell(first), second: cell(second), operators,
    settings: settings.map(({ flag, ...one }) => ({ choice: "", count: -1, items: [], ...one,
      flag: flag === undefined ? "" : String(flag) })) }) as Promise<{ zone: string; operators: boolean }>;
}

/** Retires a scene's temporary zone, leaving its furniture and the goods made in the world. */
export async function eraseZone(server: MinecraftServer, colony: string, zone: string) {
  return server.run(ERASE_ZONE, { colony, zone });
}

const ERASE_ZONE = defineTask<{ colony: string; zone: string }, { erased: boolean }>({
  name: "folkways.promo.talk.erase-zone", side: "server", timeoutMs: 20_000,
  source: javaTask({ imports: [
    "io.github.izakyl.folkways.core.colony.api.Colonies",
    "io.github.izakyl.folkways.core.front.engine.colony.ColonyFront",
  ], body: `
var args = Args.of(ctx);
var colony = Colonies.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
boolean erased = ColonyFront.of(colony).erase(UUID.fromString(args.string("zone")));
if (!erased) throw new IllegalStateException("Could not retire zone " + args.string("zone"));
return Map.of("erased", erased);
` }),
});

export type Hand = { uuid: string; doing: string; toward: string; x: number; y: number; z: number; noAi: boolean; frozen: boolean; players: string[]; held: string;
  pack: string[] };

/** What the colony has each resident doing, where it stands and what it carries, read on the server. */
export async function hands(server: MinecraftServer, uuids: string[]): Promise<Hand[]> {
  return server.run(HANDS, { uuids });
}

/** Why the colony's work is stuck: its labor census and planning examples, and why each facility named is invalid. */
export async function laborOf(server: MinecraftServer, colony: string, facilities: string[]) {
  return server.run(LABOR, { colony, facilities });
}

const LABOR = defineTask<Record<string, any>, any>({
  name: "folkways.promo.talk.labor", side: "server", timeoutMs: 20_000,
  source: javaTask({ imports: [
    "net.minecraft.server.MinecraftServer", "io.github.izakyl.folkways.core.colony.api.Colonies",
    "io.github.izakyl.folkways.core.runtime.LaborSnapshot", "io.github.izakyl.folkways.core.facility.api.Operations",
  ], body: `
var a = Args.of(ctx);
var level = ((MinecraftServer) ctx.server()).overworld();
var id = UUID.fromString(a.string("colony"));
var colony = Colonies.of(ctx.server(), id).orElseThrow();
var out = new LinkedHashMap<String, Object>();
LaborSnapshot.of(level, id).ifPresent(snap -> {
    var c = snap.census();
    out.put("submitted", c.submitted());
    out.put("phases", String.valueOf(c.phases()));
    out.put("planned", c.planned());
    out.put("unassigned", String.valueOf(c.unassigned()));
    out.put("missing", String.valueOf(c.missing()));
    out.put("standing", String.valueOf(c.standing()));
    out.put("shortages", String.valueOf(snap.shortages()));
    out.put("examples", snap.examples());
});
var facilities = new ArrayList<Object>();
for (var f : a.strings("facilities")) {
    var found = Operations.all(colony).stream().filter(o -> o.id().toString().equals(f)).findFirst();
    facilities.add(Map.of("id", f, "found", found.isPresent(), "invalid", found.map(o -> o.facility().invalidReason(level)
        .map(r -> r.getString()).orElse("")).orElse("?")));
}
out.put("facilities", facilities);
colony.service(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "fishing"), Object.class)
    .ifPresent(fishing -> {
        try {
            var field = fishing.getClass().getDeclaredField("fisheries");
            field.setAccessible(true);
            out.put("fisheries", String.valueOf(field.get(fishing)));
            var goals = fishing.getClass().getMethod("goals", io.github.izakyl.folkways.core.colony.api.ColonyView.class);
            out.put("casts", ((List<?>) goals.invoke(fishing, colony.view(level))).size());
        } catch (ReflectiveOperationException e) { out.put("fishingError", String.valueOf(e)); }
    });
return out;
` }),
});

const DRESS = defineTask<Record<string, any>, any>({
  name: "folkways.promo.talk.dress", side: "server", timeoutMs: 30_000,
  source: javaTask({ imports: IMPORTS, body: `
var a = Args.of(ctx);
var level = ((MinecraftServer) ctx.server()).overworld();
boolean park = a.flag("park", false);
var out = new ArrayList<Object>();
for (var raw : a.list("crew")) {
    var one = Args.of((Map) raw, "crew");
    if (!(level.getEntity(UUID.fromString(one.string("uuid"))) instanceof ResidentEntity body)) {
        throw new IllegalStateException("Missing resident " + one.string("uuid"));
    }
    var look = ResourceLocation.parse(one.string("look"));
    if (!ResidentLooks.pool(level.registryAccess()).containsKey(look)) throw new IllegalStateException("Look missing: " + look);
    body.setLookId(ResourceKey.create(ResidentLooks.REGISTRY, look));
    body.getNavigation().stop();
    body.clearHandPresentation();
    for (int i = 0; i < body.pack().getContainerSize(); i++) body.pack().setItem(i, ItemStack.EMPTY);
    float yaw = (float) one.number("yaw");
    body.teleportTo(one.number("x"), one.number("y"), one.number("z"));
    body.setYRot(yaw); body.setYHeadRot(yaw); body.setYBodyRot(yaw);
    body.setDeltaMovement(Vec3.ZERO);
    body.setNoAi(park);
    out.add(body.getUUID().toString());
}
return Map.of("dressed", out);
` }),
});

const ARM = defineTask<Record<string, any>, any>({
  name: "folkways.promo.talk.arm", side: "server", timeoutMs: 30_000,
  source: javaTask({ imports: IMPORTS, body: `
var a = Args.of(ctx);
var level = ((MinecraftServer) ctx.server()).overworld();
boolean park = a.flag("park", false);
var out = new ArrayList<Object>();
for (var raw : a.list("crew")) {
    var one = (Map<?, ?>) raw;
    if (!(level.getEntity(UUID.fromString(String.valueOf(one.get("uuid")))) instanceof ResidentEntity body)) {
        throw new IllegalStateException("Missing resident " + one.get("uuid"));
    }
    if (one.get("at") instanceof List<?> at && at.size() == 3) {
        body.teleportTo(((Number) at.get(0)).doubleValue(), ((Number) at.get(1)).doubleValue(), ((Number) at.get(2)).doubleValue());
        body.setDeltaMovement(Vec3.ZERO);
    }
    if (one.get("pack") instanceof List<?> pack) {
        var carried = io.github.izakyl.folkways.core.resident.api.Bodies.of(body).orElseThrow().pack();
        carried.clearContent();
        for (var entry : pack) {
            var item = (Map<?, ?>) entry;
            carried.insert(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(String.valueOf(item.get("id")))),
                ((Number) item.get("count")).intValue()));
        }
    }
    if (park) body.getNavigation().stop();
    body.setNoAi(park);
    out.add(body.getUUID().toString());
}
return Map.of("armed", out, "park", park);
` }),
});

const ZONE = defineTask<Record<string, any>, any>({
  name: "folkways.promo.talk.zone", side: "server", timeoutMs: 30_000,
  source: javaTask({ imports: [
    "net.minecraft.server.MinecraftServer", "net.minecraft.core.BlockPos", "net.minecraft.resources.ResourceLocation",
    "io.github.izakyl.folkways.core.colony.api.Colonies", "io.github.izakyl.folkways.core.item.api.ItemFilter",
    "io.github.izakyl.folkways.core.facility.api.Access", "io.github.izakyl.folkways.core.facility.api.Operators",
    "io.github.izakyl.folkways.core.front.engine.colony.ColonySettings",
    "io.github.izakyl.folkways.core.front.engine.colony.ZoneDrafts",
  ], body: `
var a = Args.of(ctx);
var level = ((MinecraftServer) ctx.server()).overworld();
var colony = Colonies.of(ctx.server(), UUID.fromString(a.string("colony"))).orElseThrow();
java.util.function.Function<String, BlockPos> pos = key -> {
    var c = a.list(key);
    return new BlockPos(((Number) c.get(0)).intValue(), ((Number) c.get(1)).intValue(), ((Number) c.get(2)).intValue());
};
var settings = ColonySettings.empty();
for (var raw : a.list("settings")) {
    var one = (Map<?, ?>) raw;
    var key = String.valueOf(one.get("key"));
    if (!String.valueOf(one.get("choice")).isEmpty()) {
        settings = settings.with(key, new ColonySettings.Value.Choice(ResourceLocation.parse(String.valueOf(one.get("choice")))));
    } else if (((Number) one.get("count")).intValue() >= 0) {
        settings = settings.with(key, new ColonySettings.Value.Count(((Number) one.get("count")).intValue()));
    } else if (!String.valueOf(one.get("flag")).isEmpty()) {
        settings = settings.with(key, new ColonySettings.Value.Flag(Boolean.parseBoolean(String.valueOf(one.get("flag")))));
    } else {
        settings = settings.with(key, new ColonySettings.Value.Items(((List<?>) one.get("items")).stream()
            .map(id -> ItemFilter.item(ResourceLocation.parse(String.valueOf(id)))).toList()));
    }
}
var zone = ZoneDrafts.zone(level, colony, ResourceLocation.parse(a.string("kind")), pos.apply("first"), pos.apply("second"), settings)
    .orElseThrow(() -> new IllegalStateException("Zone refused: " + a.string("kind")));
var operators = new HashSet<UUID>();
for (var id : a.strings("operators")) operators.add(UUID.fromString(id));
boolean assigned = operators.isEmpty() || Operators.set(colony, zone.id(), true, Optional.of(Access.only(operators, Set.of())));
return Map.of("zone", zone.id().toString(), "operators", assigned);
` }),
});

const HANDS = defineTask<{ uuids: string[] }, Hand[]>({
  name: "folkways.promo.talk.hands", side: "server", timeoutMs: 20_000,
  source: javaTask({ imports: IMPORTS, body: `
var level = ((MinecraftServer) ctx.server()).overworld();
var out = new ArrayList<Map<String, Object>>();
for (var id : Args.of(ctx).strings("uuids")) {
    if (!(level.getEntity(UUID.fromString(id)) instanceof ResidentEntity body)) continue;
    var row = new LinkedHashMap<String, Object>();
    row.put("uuid", id);
    row.put("doing", body.doing().map(d -> d.what().getPath()).orElse(""));
    row.put("toward", body.doing().map(d -> d.toward().orElse(d.what()).getPath()).orElse(""));
    row.put("x", body.getX()); row.put("y", body.getY()); row.put("z", body.getZ());
    row.put("noAi", body.isNoAi());
    row.put("frozen", ((MinecraftServer) ctx.server()).tickRateManager().isFrozen());
    var players = new ArrayList<String>();
    for (var p : ((MinecraftServer) ctx.server()).getPlayerList().getPlayers()) players.add(p.getName().getString() + "@"
        + p.level().dimension().location() + "/" + p.blockPosition().toShortString() + "/" + p.gameMode.getGameModeForPlayer()
        + "/alive=" + p.isAlive() + "/removed=" + p.isRemoved() + "/inLevel=" + level.players().contains(p)
        + "/tracking=" + level.getChunkSource().chunkMap.getPlayersWatching(body).contains(p));
    row.put("players", players);
    row.put("held", BuiltInRegistries.ITEM.getKey(body.getMainHandItem().getItem()).getPath());
    row.put("pack", io.github.izakyl.folkways.core.resident.api.Bodies.of(body).orElseThrow().pack().contents().stream().filter(stack -> !stack.isEmpty())
        .map(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath() + "x" + stack.getCount()).toList());
    out.add(row);
}
return out;
` }),
});

export type Seen = { uuid: string; motion: string; x: number; y: number; z: number; walk: number };

/** Where the client has each entity named, and the motion it shows when it is a resident. */
export async function seen(client: MinecraftClient, uuids: string[]): Promise<Seen[]> {
  return client.run(SEEN, { uuids });
}

const SEEN = defineTask<{ uuids: string[] }, Seen[]>({
  name: "folkways.promo.talk.seen", side: "client", timeoutMs: 20_000,
  source: javaTask({
    imports: ["net.minecraft.client.Minecraft", "net.minecraft.world.entity.LivingEntity",
      "io.github.izakyl.folkways.vanilla.person.ResidentEntity"],
    body: `
var mc = Minecraft.getInstance();
var out = new ArrayList<Map<String, Object>>();
for (var id : Args.of(ctx).list("uuids")) {
    var wanted = UUID.fromString(String.valueOf(id));
    for (var e : mc.level.entitiesForRendering()) if (e.getUUID().equals(wanted) && e instanceof LivingEntity living) {
        out.add(Map.of("uuid", wanted.toString(), "motion", e instanceof ResidentEntity r ? r.workMotion().id() : "",
            "x", e.getX(), "y", e.getY(), "z", e.getZ(), "walk", (double) living.walkAnimation.speed()));
    }
}
return out;
`,
  }),
});
