import { expect, test } from "@playwright/test";
import { existsSync, mkdirSync, writeFileSync } from "node:fs";
import path from "node:path";
import { camera, defineTask, javaTask, media, world } from "@izakyl/blockwright-minecraft";
import { cameraLookingAt } from "@izakyl/blockwright-minecraft/internal";
import { waitForGroundedPlayer, type Vec } from "../shared/colony/colony-founding";
import { frames } from "../shared/harness/bw-helpers";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { tracePath } from "../shared/harness/out-paths";
import { VisualRun } from "../shared/capture/visual-kit";

// A review film of every ResidentMotion, for a skin (vanilla humanoid) resident and a Wine Fox model resident
// standing side by side, plus walking against running, a real flight from a hostile mob and a real fisher at work on
// a shore. Each motion is reached through the state production sets (the Doing a node publishes, its work gesture,
// the leisure motion, a real bed, cargo in the pack while walking), never by writing the synced motion field. Kitchen
// work stands at Kaleidoscope Cookery's own appliances with its own tools and food, worked through the appliances'
// own calls while filming. FOLKWAYS_MOTIONS=a,b films only the named motions.

type Staged = { skin: string; model: string; origin: Vec };
type Seen = { uuid: string; motion: string; sleeping: boolean; cast: number[] | null; walk: number;
  passenger: boolean; held: string; look: string; x: number; y: number; z: number; clips: Record<string, string> };
type Clip = { motion: string; kind: "motion" | "gait" | "fishing"; video: string; stills: string[];
  expected: Record<string, string>; seen: Seen[]; props: string };

// Motion → (production id, props). Leisure motions set the same leisure motion and Doing the leisure session sets.
const MOTIONS: Array<{ motion: string; props: string }> = [
  { motion: "hoeing", props: "iron hoe over turned farmland" },
  { motion: "harvesting", props: "ripe wheat on farmland" },
  { motion: "chopping_wood", props: "iron axe, an oak log" },
  { motion: "herding", props: "shears, a sheep" },
  { motion: "fishing", props: "fishing rod, cast line into a pond in front" },
  { motion: "chopping", props: "Cookery iron kitchen knife, a porkchop cut on a Cookery chopping board on an oak table" },
  { motion: "cooking", props: "Cookery kitchen shovel, oil and pork stir-fried in a Cookery pot on a lit stove" },
  { motion: "preparing", props: "Cookery stuffed dough laid into a Cookery steamer on a lit stove" },
  { motion: "serving", props: "a Cookery spicy chicken dish taken out of a Cookery pot" },
  { motion: "crafting", props: "a crafting table" },
  { motion: "patrolling", props: "an iron sword" },
  { motion: "dining", props: "a cake in front" },
  { motion: "drinking", props: "a honey bottle, a slab table" },
  { motion: "petting", props: "a sitting wolf" },
  { motion: "relaxing", props: "flowers" },
  { motion: "sleeping", props: "red beds" },
];

const IMPORTS = [
  "net.minecraft.server.MinecraftServer", "net.minecraft.server.level.ServerLevel",
  "net.minecraft.core.BlockPos", "net.minecraft.core.Direction",
  "net.minecraft.resources.ResourceLocation", "net.minecraft.resources.ResourceKey",
  "net.minecraft.world.entity.EntityType", "net.minecraft.world.entity.Mob",
  "net.minecraft.world.entity.animal.Sheep", "net.minecraft.world.entity.animal.Wolf",
  "net.minecraft.world.item.ItemStack", "net.minecraft.world.item.Items",
  "net.minecraft.world.level.block.Blocks", "net.minecraft.world.level.block.BedBlock",
  "net.minecraft.world.level.block.CropBlock", "net.minecraft.world.level.block.SlabBlock",
  "net.minecraft.world.level.block.HorizontalDirectionalBlock",
  "net.minecraft.world.level.block.state.properties.BedPart",
  "net.minecraft.world.level.block.state.properties.SlabType",
  "net.minecraft.world.level.block.state.properties.BlockStateProperties",
  "net.minecraft.world.phys.AABB", "net.minecraft.world.phys.Vec3",
  "net.neoforged.neoforge.common.NeoForge", "net.neoforged.neoforge.event.tick.ServerTickEvent",
  "io.github.izakyl.folkways.core.colony.api.Colonies", "io.github.izakyl.folkways.core.colony.api.Claimed",
  "io.github.izakyl.folkways.core.resident.api.Doing", "io.github.izakyl.folkways.core.resident.api.Doings",
  "io.github.izakyl.folkways.core.resident.api.WorkGesture",
  "io.github.izakyl.folkways.core.vocation.api.Vocations",
  "io.github.izakyl.folkways.core.front.engine.colony.ZoneDrafts",
  "io.github.izakyl.folkways.core.front.engine.colony.ColonySettings",
  "io.github.izakyl.folkways.vanilla.person.PersonBody", "io.github.izakyl.folkways.vanilla.person.PersonContent",
  "io.github.izakyl.folkways.vanilla.person.ResidentEntity",
  "io.github.izakyl.folkways.vanilla.person.look.ResidentLooks",
  "io.github.izakyl.folkways.vanilla.fishing.FishingContent",
  "com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks", "com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems",
  "com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.PotBlockEntity",
  "com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.ChoppingBoardBlockEntity",
  "com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.SteamerBlockEntity",
  "com.github.ysbbbbbb.kaleidoscopecookery.block.kitchen.StoveBlock",
  "net.minecraft.core.registries.BuiltInRegistries",
];

// Shared helpers for every server task: build a resident with a given look, reset one between clips.
const MEMBERS = `
static ResidentEntity spawn(ServerLevel level, String look, BlockPos at) {
    var id = ResourceLocation.parse(look);
    if (!ResidentLooks.pool(level.registryAccess()).containsKey(id)) throw new IllegalStateException("Look missing: " + id);
    var body = PersonBody.RESIDENT.get().create(level);
    body.setLookId(ResourceKey.create(ResidentLooks.REGISTRY, id));
    body.setPersistenceRequired();
    body.setInvulnerable(true);
    body.moveTo(Vec3.atBottomCenterOf(at), 180, 0);
    body.setYHeadRot(180);
    body.setYBodyRot(180);
    body.foodLevel(20);
    level.addFreshEntity(body);
    return body;
}
static void reset(ResidentEntity body, BlockPos at, float yaw) {
    body.getPersistentData().remove("folkways_test:lane");
    body.getPersistentData().remove("folkways_test:kitchen");
    if (body.isSleeping()) body.stopSleeping();
    body.stopRiding();
    body.getNavigation().stop();
    body.setNoAi(true);
    body.clearDoing();
    body.leisureMotion("");
    body.clearHandPresentation();
    body.workGesture(WorkGesture.NONE);
    for (int i = 0; i < body.pack().getContainerSize(); i++) body.pack().setItem(i, ItemStack.EMPTY);
    body.setDeltaMovement(Vec3.ZERO);
    body.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
    body.setOnGround(true);
    face(body, yaw);
}
static void face(ResidentEntity body, float yaw) {
    body.setYRot(yaw); body.setYHeadRot(yaw); body.setYBodyRot(yaw); body.setXRot(0);
}
static void doing(ResidentEntity body, String id) {
    body.setDoing(Doing.open(ResourceLocation.parse(id)));
}
static ItemStack kc(String id) {
    return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("kaleidoscope_cookery", id)));
}
// A Cookery stove, lit, with an appliance on top facing the resident who works it from the south.
static BlockPos stove(ServerLevel level, BlockPos front, net.minecraft.world.level.block.Block on) {
    level.setBlock(front, ModBlocks.STOVE.get().defaultBlockState()
        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH).setValue(StoveBlock.LIT, true), 3);
    var top = on.defaultBlockState();
    if (top.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) top = top.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
    level.setBlock(front.above(), top, 3);
    return front.above();
}
// The appliance keeps working while filmed: a cut on the board, a stir in the pot, through their own calls.
static void kitchen(ResidentEntity body, String kind, BlockPos at, int every) {
    var tag = new net.minecraft.nbt.CompoundTag();
    tag.putString("kind", kind); tag.putLong("at", at.asLong()); tag.putInt("every", every);
    body.getPersistentData().put("folkways_test:kitchen", tag);
}
`;

const INIT = defineTask<{ player: string }, Staged>({
  name: "folkways.visual.motions.init", side: "server", timeoutMs: 30_000,
  source: javaTask({ imports: IMPORTS, members: MEMBERS, body: `
var server = (MinecraftServer) ctx.server();
var level = server.overworld();
var player = server.getPlayerList().getPlayerByName(Args.of(ctx).string("player"));
var o = player.blockPosition().offset(6, 0, 8);
for (var at : BlockPos.betweenClosed(o.offset(-8, -3, -12), o.offset(14, 6, 10))) {
    level.setBlock(at, at.getY() == o.getY() - 1 ? Blocks.GRASS_BLOCK.defaultBlockState()
        : at.getY() < o.getY() - 1 ? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
}
var skin = spawn(level, "folkways_vanilla:alex_wide", o);
var model = spawn(level, "touhou_little_maid:maid/geckolib/winefox", o.east(4));
// The lineup stays outside any colony: a colony settles an idle member's Doing on its own, which would overwrite
// the staged one.
for (var body : List.of(skin, model)) {
    for (var vocation : Vocations.all()) {
        body.licences().trade(vocation).ifPresent(trade -> body.licences().allow(trade, false));
    }
    reset(body, body.blockPosition(), 180);
}
// Walking clips: pace a lane back and forth through ordinary navigation, at the speed the lane names.
NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
    for (var body : List.of(skin, model)) {
        var data = body.getPersistentData();
        if (!body.isRemoved() && data.contains("folkways_test:kitchen")) {
            var work = data.getCompound("folkways_test:kitchen");
            var at = BlockPos.of(work.getLong("at"));
            if (level.getGameTime() % work.getInt("every") == 0) {
                if (level.getBlockEntity(at) instanceof ChoppingBoardBlockEntity board) {
                    if (board.getCurrentCutStack().isEmpty()) board.onPutItem(level, body, new ItemStack(Items.PORKCHOP));
                    else board.onCutItem(level, body, body.getMainHandItem());
                } else if (level.getBlockEntity(at) instanceof PotBlockEntity pot) {
                    pot.onShovelHit(level, body, body.getMainHandItem());
                } else if (level.getBlockEntity(at) instanceof SteamerBlockEntity basket
                        && !basket.placeFood(level, body, body.getMainHandItem().copy())) {
                    basket.getItems().clear();
                    basket.setChanged();
                    level.sendBlockUpdated(at, level.getBlockState(at), level.getBlockState(at), 3);
                }
                for (var drop : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(at).inflate(3))) drop.discard();
            }
        }
        if (body.isRemoved() || !data.contains("folkways_test:lane")) continue;
        var lane = data.getCompound("folkways_test:lane");
        if (!body.getNavigation().isDone()) continue;
        boolean out = !lane.getBoolean("out");
        lane.putBoolean("out", out);
        double z = out ? lane.getDouble("z1") : lane.getDouble("z0");
        body.getNavigation().moveTo(lane.getDouble("x"), lane.getDouble("y"), z, lane.getDouble("speed"));
    }
});
return Map.of("skin", skin.getUUID().toString(), "model", model.getUUID().toString(),
    "origin", Map.of("x", o.getX(), "y", o.getY(), "z", o.getZ()));
` }) });

const STAGE = defineTask<Staged & { motion: string }, { motion: string; doing: string; now: string[] }>({
  name: "folkways.visual.motions.stage", side: "server", timeoutMs: 30_000,
  source: javaTask({ imports: IMPORTS, members: MEMBERS, body: `
var a = Args.of(ctx);
var server = (MinecraftServer) ctx.server();
var level = server.overworld();
var o = a.blockPos("origin");
var skin = (ResidentEntity) level.getEntity(UUID.fromString(a.string("skin")));
var model = (ResidentEntity) level.getEntity(UUID.fromString(a.string("model")));
String motion = a.string("motion");
var bodies = List.of(skin, model);
// The camera stands north looking south, so east is on the left: the skin resident on the left.
var cells = List.of(o.east(4), o);
for (int i = 0; i < 2; i++) reset(bodies.get(i), cells.get(i), 180);
// Clear last clip's props: blocks in the staging box, and every prop animal.
for (var at : BlockPos.betweenClosed(o.offset(-6, -2, -8), o.offset(10, 4, 8))) {
    level.setBlock(at, at.getY() == o.getY() - 1 ? Blocks.GRASS_BLOCK.defaultBlockState()
        : at.getY() < o.getY() - 1 ? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
}
for (var e : level.getEntities((net.minecraft.world.entity.Entity) null, new AABB(o).inflate(14),
        e -> e.getTags().contains("folkways_test_prop") || e instanceof net.minecraft.world.entity.item.ItemEntity)) e.discard();
String doing = "";
for (int i = 0; i < 2; i++) {
    var body = bodies.get(i);
    var at = cells.get(i);
    var front = at.north();
    int outer = i == 0 ? 1 : -1; // the side away from the other resident
    switch (motion) {
        case "hoeing" -> {
            for (var c : BlockPos.betweenClosed(front.offset(-1, -1, -1), front.offset(1, -1, 0)))
                level.setBlock(c, Blocks.FARMLAND.defaultBlockState(), 2);
            body.presentHeldItem(new ItemStack(Items.IRON_HOE));
            doing(body, doing = "folkways_vanilla:tilling");
        }
        case "harvesting" -> {
            for (var c : BlockPos.betweenClosed(front.west(), front.east())) {
                level.setBlock(c.below(), Blocks.FARMLAND.defaultBlockState(), 2);
                level.setBlock(c, Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7), 2);
            }
            doing(body, doing = "folkways_vanilla:harvesting");
        }
        case "chopping_wood" -> {
            level.setBlock(front, Blocks.OAK_LOG.defaultBlockState(), 2);
            body.presentHeldItem(new ItemStack(Items.IRON_AXE));
            doing(body, doing = "folkways_vanilla:felling");
        }
        case "herding" -> {
            var sheep = EntityType.SHEEP.create(level);
            // The clips turn to the resident's right (east), so the animal stands there for both.
            sheep.moveTo(at.getX() + 1.8, at.getY(), at.getZ() - .4, 90, 0);
            sheep.setNoAi(true); sheep.setInvulnerable(true); sheep.addTag("folkways_test_prop");
            level.addFreshEntity(sheep);
            body.presentHeldItem(new ItemStack(Items.SHEARS));
            doing(body, doing = "folkways_vanilla:shearing");
        }
        case "fishing" -> {
            for (var c : BlockPos.betweenClosed(o.offset(-3, -2, -6), o.offset(7, -1, -3)))
                level.setBlock(c, Blocks.WATER.defaultBlockState(), 2);
            var cell = at.offset(0, -1, -4);
            body.presentHeldItem(new ItemStack(Items.FISHING_ROD));
            doing(body, doing = "folkways_vanilla:fishing");
            body.workGesture(WorkGesture.CAST);
            WorkGesture.CAST.present(body, Optional.of(cell));
        }
        case "chopping" -> {
            // A chopping board on a table, a porkchop on it already cut once: the board shows how far it has gone.
            level.setBlock(front, ModBlocks.TABLE_OAK.get().defaultBlockState(), 3);
            level.setBlock(front.above(), ModBlocks.CHOPPING_BOARD.get().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH), 3);
            var knife = new ItemStack(ModItems.IRON_KITCHEN_KNIFE.get());
            body.presentHeldItem(knife);
            if (level.getBlockEntity(front.above()) instanceof ChoppingBoardBlockEntity board) {
                board.onPutItem(level, body, new ItemStack(Items.PORKCHOP));
                board.onCutItem(level, body, knife);
            }
            kitchen(body, "cut", front.above(), 24);
            doing(body, doing = "folkways_vanilla:chopping_food");
        }
        case "cooking" -> {
            // Oil and pork in a pot on a lit stove, stirred with the kitchen shovel as the pot's own stir-fry asks.
            var pot = stove(level, front, ModBlocks.POT.get());
            var shovel = new ItemStack(ModItems.KITCHEN_SHOVEL.get());
            body.presentHeldItem(shovel);
            if (level.getBlockEntity(pot) instanceof PotBlockEntity cooker) {
                cooker.onPlaceOil(level, body, new ItemStack(ModItems.OIL.get()));
                for (int n = 0; n < 3; n++) cooker.addIngredient(level, body, new ItemStack(Items.PORKCHOP));
            }
            kitchen(body, "stir", pot, 36);
            doing(body, doing = "folkways_vanilla:cooking_food");
        }
        case "preparing" -> {
            // Loading a steamer set on the ground, its lid off: buns already laid in, the next in hand, one more laid
            // in with each reach while filming.
            level.setBlock(front, ModBlocks.STEAMER.get().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH), 3);
            var dough = new ItemStack(ModItems.STUFFED_DOUGH_FOOD.get());
            if (level.getBlockEntity(front) instanceof SteamerBlockEntity basket) {
                for (int n = 0; n < 2; n++) basket.placeFood(level, body, dough.copy());
            }
            body.presentHeldItem(dough);
            kitchen(body, "load", front, 48);
            doing(body, doing = "folkways_vanilla:preparing_food");
        }
        case "serving" -> {
            // Taking a stir-fry out of the pot into a bowl, as a Cookery pot's take-out sets it: the Doing names the
            // dish, and the resident shows it in place of the bowl.
            // The pot stands beside the resident, on the side away from the other, so the dish held out is in view.
            stove(level, at.east(outer), ModBlocks.POT.get());
            body.presentHeldItem(new ItemStack(Items.BOWL));
            body.setDoing(Doing.open(ResourceLocation.parse(doing = "folkways_vanilla:serving_food"))
                .about(Optional.of(kc("spicy_chicken").getDescriptionId())));
        }
        case "crafting" -> {
            level.setBlock(front, Blocks.CRAFTING_TABLE.defaultBlockState(), 2);
            doing(body, doing = "folkways_vanilla:crafting");
        }
        case "patrolling" -> {
            body.presentHeldItem(new ItemStack(Items.IRON_SWORD));
            doing(body, doing = "folkways_vanilla:patrolling");
        }
        case "dining", "drinking" -> {
            boolean drink = motion.equals("drinking");
            // Low furniture, so it does not hide the diner: a half-slab table, or the cake itself.
            level.setBlock(front, drink ? Blocks.OAK_SLAB.defaultBlockState() : Blocks.CAKE.defaultBlockState(), 2);
            if (drink) body.presentHeldItem(new ItemStack(Items.HONEY_BOTTLE));
            // What Dining's meal and bar-drink gestures set on a diner standing at basic furniture.
            doing(body, doing = drink ? "folkways_vanilla:dining_drinking" : "folkways_vanilla:dining_eating");
            body.leisureMotion(drink ? "drinking" : "dining");
        }
        case "petting", "relaxing" -> {
            // What a Leisure session sets: the session kind as both the Doing and the leisure motion.
            doing(body, doing = "folkways_vanilla:" + motion);
            body.leisureMotion(motion);
            if (motion.equals("petting")) {
                var wolf = EntityType.WOLF.create(level);
                // Beside the resident, as a petting session stands next to the animal.
                wolf.moveTo(at.getX() + 1.6, at.getY(), at.getZ() + .5, 90, 0);
                wolf.setYHeadRot(90); wolf.setYBodyRot(90);
                wolf.setNoAi(true); wolf.setInvulnerable(true); wolf.setInSittingPose(true);
                wolf.addTag("folkways_test_prop");
                level.addFreshEntity(wolf);
            }
            if (motion.equals("relaxing")) {
                for (var c : List.of(at.west(), at.east(), front.west(), front.east()))
                    level.setBlock(c, (c.getX() + c.getZ()) % 2 == 0 ? Blocks.POPPY.defaultBlockState()
                        : Blocks.DANDELION.defaultBlockState(), 2);
            }
        }
        case "sleeping" -> {
            // The bed lies toward the camera; LIE starts sleeping from the pillow end, as production does.
            var foot = at;
            level.setBlock(foot, Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH)
                .setValue(BedBlock.PART, BedPart.FOOT), 2);
            level.setBlock(foot.north(), Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH)
                .setValue(BedBlock.PART, BedPart.HEAD), 2);
            doing(body, doing = "folkways_vanilla:sleeping");
            body.workGesture(WorkGesture.LIE);
            WorkGesture.LIE.perform(body, 0, foot);
        }
        case "walking", "running" -> {
            var lane = new net.minecraft.nbt.CompoundTag();
            lane.putDouble("x", at.getX() + .5); lane.putDouble("y", at.getY());
            lane.putDouble("z0", at.getZ() + 4.5); lane.putDouble("z1", at.getZ() - 1.5);
            lane.putDouble("speed", motion.equals("running") ? 1.9 : 1.0);
            body.teleportTo(at.getX() + .5, at.getY(), at.getZ() + 4.5);
            body.setNoAi(false);
            body.getPersistentData().put("folkways_test:lane", lane);
        }
        default -> throw new IllegalArgumentException("Unknown motion " + motion);
    }
}
return Map.of("motion", motion, "doing", doing, "now", List.of(skin.workMotion().id(), model.workMotion().id()));
` }) });

const PROBE = defineTask<{ uuids: string[] }, Record<string, unknown>[]>({
  name: "folkways.visual.motions.probe", side: "server", timeoutMs: 20_000,
  source: javaTask({ imports: IMPORTS, body: `
var level = ((MinecraftServer) ctx.server()).overworld();
var out = new ArrayList<Map<String, Object>>();
for (var id : Args.of(ctx).list("uuids")) {
    var body = (ResidentEntity) level.getEntity(UUID.fromString(String.valueOf(id)));
    var row = new LinkedHashMap<String, Object>();
    row.put("motion", body.workMotion().id());
    row.put("doing", body.doing().map(d -> d.toString()).orElse(""));
    row.put("leisure", body.leisureMotion());
    row.put("colony", body.colonyId().map(Object::toString).orElse(""));
    row.put("noAi", body.isNoAi());
    row.put("removed", body.isRemoved());
    out.add(row);
}
return out;
` }) });

// Read back what the client renders from: the synced motion, sleep, the cast line and the stride.
const SEEN = defineTask<{ uuids: string[]; ground?: boolean }, Seen[]>({
  name: "folkways.visual.motions.seen", side: "client", timeoutMs: 20_000,
  source: javaTask({
    imports: ["net.minecraft.client.Minecraft", "net.minecraft.core.registries.BuiltInRegistries",
      "io.github.izakyl.folkways.vanilla.person.ResidentEntity",
      "io.github.izakyl.folkways.vanilla.person.ResidentGeoBackend"],
    body: `
var a = Args.of(ctx);
var mc = Minecraft.getInstance();
var out = new ArrayList<Map<String, Object>>();
for (var id : a.list("uuids")) {
    var wanted = UUID.fromString(String.valueOf(id));
    ResidentEntity found = null;
    for (var e : mc.level.entitiesForRendering()) if (e.getUUID().equals(wanted) && e instanceof ResidentEntity r) found = r;
    if (found == null) throw new IllegalStateException("Resident not on client: " + wanted);
    // NoAI bodies run no travel physics, and the spawn packet does not carry onGround: ground them as the
    // server has, or Touhou Little Maid rigs pick their jump clip.
    if (a.flag("ground", false) && found.isNoAi() && !found.isSleeping() && !found.isPassenger()) found.setOnGround(true);
    var row = new LinkedHashMap<String, Object>();
    row.put("uuid", wanted.toString());
    row.put("motion", found.workMotion().id());
    row.put("sleeping", found.isSleeping());
    row.put("cast", found.castLine().map(c -> (Object) List.of(c.getX(), c.getY(), c.getZ())).orElse(null));
    row.put("walk", found.walkAnimation.speed());
    row.put("passenger", found.isPassenger());
    row.put("held", BuiltInRegistries.ITEM.getKey(found.getMainHandItem().getItem()).toString());
    row.put("look", found.lookId().map(k -> k.location().toString()).orElse(""));
    row.put("x", found.getX()); row.put("y", found.getY()); row.put("z", found.getZ());
    // For model looks: the clip each GeckoLib controller is playing, so walk and run read back by name.
    var clips = new TreeMap<String, String>();
    try {
        var instance = ResidentGeoBackend.Crew.class.getDeclaredField("INSTANCE");
        instance.setAccessible(true);
        var crew = (ResidentGeoBackend.Crew) instance.get(null);
        var manager = crew.getAnimatableInstanceCache().<ResidentGeoBackend.Crew>getManagerForId(found.getId());
        for (var c : manager.getAnimationControllers().values()) {
            var queued = c.getCurrentAnimation();
            if (queued != null) clips.put(c.getName(), queued.animation().name() + " " + c.getAnimationState());
        }
    } catch (Exception | LinkageError e) {
        clips.put("error", e.toString());
    }
    row.put("clips", clips);
    out.add(row);
}
return out;
` }),
});

// The lineup joins a colony of its own, as the fear urge runs only for members, and each resident is struck by a
// husk (a zombie that does not burn by day) that keeps it as its target; striking again every few seconds keeps the danger fresh while filming.
const FLEE = defineTask<Staged, { colony: string; zombies: string[] }>({
  name: "folkways.visual.motions.flee", side: "server", timeoutMs: 30_000,
  source: javaTask({ imports: [...IMPORTS, "net.minecraft.world.entity.monster.Husk"], members: MEMBERS, body: `
var a = Args.of(ctx);
var server = (MinecraftServer) ctx.server();
var level = server.overworld();
var o = a.blockPos("origin");
var bodies = List.of((ResidentEntity) level.getEntity(UUID.fromString(a.string("skin"))),
    (ResidentEntity) level.getEntity(UUID.fromString(a.string("model"))));
var cells = List.of(o.east(4), o);
for (var at : BlockPos.betweenClosed(o.offset(-6, -2, -8), o.offset(10, 4, 8))) {
    level.setBlock(at, at.getY() == o.getY() - 1 ? Blocks.GRASS_BLOCK.defaultBlockState()
        : at.getY() < o.getY() - 1 ? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
}
var colony = Colonies.mint(server);
var zombies = new ArrayList<String>();
for (int i = 0; i < 2; i++) {
    var body = bodies.get(i);
    reset(body, cells.get(i), 90);
    colony.hold(PersonContent.ID, Claimed.Entity.of(body)).orElseThrow();
    body.setNoAi(false);
    var zombie = EntityType.HUSK.create(level);
    zombie.moveTo(cells.get(i).getX() + 5.5, o.getY(), cells.get(i).getZ() + .5, 90, 0);
    zombie.setNoAi(true); zombie.setInvulnerable(true); zombie.setSilent(true); zombie.addTag("folkways_test_prop");
    level.addFreshEntity(zombie);
    zombie.setTarget(body);
    body.setLastHurtByMob(zombie);
    zombies.add(zombie.getUUID().toString());
    var chase = new net.minecraft.nbt.CompoundTag();
    chase.putUUID("zombie", zombie.getUUID());
    body.getPersistentData().put("folkways_test:chase", chase);
}
NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
    if (level.getGameTime() % 40 != 0) return;
    for (var body : bodies) {
        var data = body.getPersistentData();
        if (body.isRemoved() || !data.contains("folkways_test:chase")) continue;
        if (level.getEntity(data.getCompound("folkways_test:chase").getUUID("zombie")) instanceof Husk zombie) {
            zombie.setTarget(body);
            body.setLastHurtByMob(zombie);
        }
    }
});
return Map.of("colony", colony.id().toString(), "zombies", zombies);
` }) });

const FLEE_END = defineTask<Staged, boolean>({
  name: "folkways.visual.motions.flee-end", side: "server", timeoutMs: 20_000,
  source: javaTask({ imports: IMPORTS, members: MEMBERS, body: `
var a = Args.of(ctx);
var level = ((MinecraftServer) ctx.server()).overworld();
for (var id : List.of(a.string("skin"), a.string("model"))) {
    var body = (ResidentEntity) level.getEntity(UUID.fromString(id));
    body.getPersistentData().remove("folkways_test:chase");
    body.setLastHurtByMob(null);
    body.setNoAi(true);
}
for (var e : level.getEntities((net.minecraft.world.entity.Entity) null, new AABB(a.blockPos("origin")).inflate(40),
        e -> e.getTags().contains("folkways_test_prop"))) e.discard();
return true;
` }) });

type Fisher = { uuid: string; look: string; doing: string; cast: number[] | null; x: number; y: number; z: number;
  feetFluid: string; headFluid: string; castFluid: string; castOpenAbove: boolean; castDistance: number };

const FISH_SETUP = defineTask<{ origin: Vec }, { colony: string; fishers: string[]; shore: Vec }>({
  name: "folkways.visual.motions.fish-setup", side: "server", timeoutMs: 30_000,
  source: javaTask({ imports: IMPORTS, members: MEMBERS, body: `
var a = Args.of(ctx);
var server = (MinecraftServer) ctx.server();
var level = server.overworld();
var origin = a.blockPos("origin");
// The shore lies west of a pond: dry grass down to the water's edge, then shallow water, then open water
// at least three blocks out.
var f = origin.south(26);
for (var at : BlockPos.betweenClosed(f.offset(-8, -4, -8), f.offset(16, 6, 8))) {
    int dx = at.getX() - f.getX(), dz = at.getZ() - f.getZ(), dy = at.getY() - f.getY();
    boolean pond = dx >= 1 && dx <= 12 && Math.abs(dz) <= 5;
    var state = dy >= 0 ? Blocks.AIR.defaultBlockState()
        : pond && dy >= (dx <= 2 ? -1 : -3) ? Blocks.WATER.defaultBlockState()
        : dy == -1 ? Blocks.GRASS_BLOCK.defaultBlockState()
        : pond ? Blocks.SAND.defaultBlockState() : Blocks.DIRT.defaultBlockState();
    level.setBlock(at, state, 2);
}
var colony = Colonies.mint(server);
var fishers = new ArrayList<String>();
var looks = List.of("folkways_vanilla:alex_wide", "touhou_little_maid:maid/geckolib/winefox");
for (int i = 0; i < looks.size(); i++) {
    var body = spawn(level, looks.get(i), f.offset(-6, 0, i == 0 ? -3 : 3));
    colony.hold(PersonContent.ID, Claimed.Entity.of(body)).orElseThrow();
    for (var vocation : Vocations.all()) {
        body.licences().trade(vocation).ifPresent(trade ->
            body.licences().allow(trade, vocation.id().equals(FishingContent.VOCATION)));
    }
    body.pack().setItem(0, new ItemStack(Items.FISHING_ROD));
    body.setNoAi(false);
    fishers.add(body.getUUID().toString());
}
// Two fishing zones painted over the shore and the water, as a player paints them: one fisher each.
for (int side : new int[] {-1, 1}) {
    ZoneDrafts.zone(level, colony, FishingContent.FISHERY, f.offset(-2, -3, side * 2), f.offset(7, 1, side * 5),
        ColonySettings.empty()).orElseThrow();
}
return Map.of("colony", colony.id().toString(), "fishers", fishers,
    "shore", Map.of("x", f.getX(), "y", f.getY(), "z", f.getZ()));
` }) });

const FISH_READ = defineTask<{ uuids: string[] }, Fisher[]>({
  name: "folkways.visual.motions.fish-read", side: "server", timeoutMs: 20_000,
  source: javaTask({ imports: [...IMPORTS, "net.minecraft.core.registries.BuiltInRegistries"], body: `
var a = Args.of(ctx);
var level = ((MinecraftServer) ctx.server()).overworld();
var out = new ArrayList<Map<String, Object>>();
for (var id : a.list("uuids")) {
    var body = (ResidentEntity) level.getEntity(UUID.fromString(String.valueOf(id)));
    var row = new LinkedHashMap<String, Object>();
    row.put("uuid", body.getUUID().toString());
    row.put("look", body.lookId().map(k -> k.location().toString()).orElse(""));
    row.put("doing", body.doing().map(d -> d.what().toString()).orElse(""));
    var feet = BlockPos.containing(body.getX(), body.getY() + .1, body.getZ());
    var head = BlockPos.containing(body.getEyePosition());
    row.put("feetFluid", BuiltInRegistries.FLUID.getKey(level.getFluidState(feet).getType()).toString());
    row.put("headFluid", BuiltInRegistries.FLUID.getKey(level.getFluidState(head).getType()).toString());
    row.put("x", body.getX()); row.put("y", body.getY()); row.put("z", body.getZ());
    var cast = body.castLine();
    row.put("cast", cast.map(c -> (Object) List.of(c.getX(), c.getY(), c.getZ())).orElse(null));
    row.put("castFluid", cast.map(c -> BuiltInRegistries.FLUID.getKey(level.getFluidState(c).getType()).toString()).orElse(""));
    row.put("castOpenAbove", cast.map(c -> level.getBlockState(c.above()).isAir()).orElse(false));
    row.put("castDistance", cast.map(c -> Math.hypot(c.getX() + .5 - body.getX(), c.getZ() + .5 - body.getZ())).orElse(-1.0));
    out.add(row);
}
return out;
` }) });

test("every resident motion, skin and Wine Fox side by side, and a real fisher on a shore", async ({}, info) => {
  test.setTimeout(30 * 60_000);
  const run = new VisualRun("resident-motions");
  const id = newRunId();
  const clips: Clip[] = [];
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      config: "blockwright.toml#maids-cookery",
      server: { instance: `visual-motions-server-${id}`, startFrozen: false, trace: tracePath("visual", "motions-server") },
      client: { instance: `visual-motions-client-${id}`, trace: tracePath("visual", "motions-client") },
      snapshot: { entityTypes: ["folkways_vanilla:resident"] },
    });
    const { server, client } = pair;
    const player = await waitForGroundedPlayer(server);
    for (const command of ["gamerule doMobSpawning false", "gamerule doDaylightCycle false", "time set 1000",
      "weather clear", "gamerule doWeatherCycle false", `gamemode spectator ${player.name}`]) {
      await world.command(server, command);
    }
    const staged = await server.run(INIT, { player: player.name });
    run.note("staged", staged);
    const o = staged.origin;
    await world.command(server, `tp ${player.name} ${o.x + 2} ${o.y + 3} ${o.z - 8}`);
    await camera.hud(client, false);
    const uuids = [staged.skin, staged.model];

    const still = async (name: string) => {
      const file = path.join(run.dir, `${name}.png`);
      await media.screenshot(client, { path: file, hideGui: true });
      await info.attach(name, { path: file, contentType: "image/png" });
      return path.relative(process.cwd(), file);
    };
    const film = async (name: string, seconds: number, stills: number[], watch?: () => Promise<void>) => {
      const file = path.join(run.dir, `${name}.mp4`);
      const recording = await media.record(client, { path: file, fps: 30 });
      const taken: string[] = [];
      const started = Date.now();
      try {
        for (const [index, at] of stills.entries()) {
          await waitUntil(started + at * 1000, watch);
          taken.push(await still(`${name}-${index + 1}`));
        }
        await waitUntil(started + seconds * 1000, watch);
      } finally {
        const stopped = await recording.stop();
        run.note(`recording-${name}`, stopped);
      }
      await info.attach(name, { path: file, contentType: "video/mp4" });
      return { video: path.relative(process.cwd(), file), stills: taken };
    };

    // Lineup: skin on the left, Wine Fox on the right, both facing a camera set high in front.
    const mid = { x: o.x + 2.5, y: o.y, z: o.z + 0.5 };
    const aim = async (eye: Vec, target: Vec, fov = 55) => {
      await camera.set(client, { position: eye, ...cameraLookingAt(eye, target), fov });
      await frames(client, 5);
    };
    const front = () => aim({ x: mid.x + 1.0, y: o.y + 2.5, z: o.z - 4.4 }, { x: mid.x, y: o.y + 0.85, z: mid.z - 0.2 }, 44);
    const lane = () => aim({ x: mid.x + 1.5, y: o.y + 2.8, z: o.z - 6.5 }, { x: mid.x, y: o.y + 0.8, z: mid.z + 1.5 }, 50);

    const only = (process.env.FOLKWAYS_MOTIONS ?? "").split(",").filter(Boolean);
    const wanted = (motion: string) => only.length === 0 || only.includes(motion);
    for (const [index, { motion, props }] of [...MOTIONS, { motion: "walking", props: "pacing a lane at walking speed" },
      { motion: "running", props: "pacing a lane at running speed" }].entries()) {
      if (!wanted(motion)) continue;
      const moving = ["walking", "running"].includes(motion);
      const result = await server.run(STAGE, { ...staged, motion });
      await (moving ? lane() : front());
      const expected = motion === "walking" || motion === "running" ? "" : motion;
      run.note(`stage-${motion}`, result);
      await expect.poll(async () => (await client.run(SEEN, { uuids, ground: true })).map(row => row.motion),
        { timeout: 15_000, message: `${motion}: client motion` }).toEqual([expected, expected])
        .catch(async error => {
          throw new Error(`${error}\nstaged: ${JSON.stringify(result)}\nserver: ${JSON.stringify(await server.run(PROBE, { uuids }))}`);
        });
      await new Promise(resolve => setTimeout(resolve, moving ? 400 : 1200));
      const seen: Seen[] = [];
      const name = `${String(index + 1).padStart(2, "0")}-${motion}`;
      const taken = await film(name, 4, [1.2, 2.8], async () => {
        const rows = await client.run(SEEN, { uuids, ground: true });
        seen.push(...rows);
      });
      // Every sample taken while filming must still show the expected motion on both residents.
      const wrong = seen.filter(row => row.motion !== expected);
      expect(wrong, `${motion}: motion read back from the client while filming`).toEqual([]);
      if (motion === "sleeping") expect(seen.every(row => row.sleeping)).toBe(true);
      if (motion === "fishing") expect(seen.every(row => row.cast !== null && row.held === "minecraft:fishing_rod")).toBe(true);
      if (moving) {
        const strides = uuids.map(uuid => Math.max(...seen.filter(row => row.uuid === uuid).map(row => row.walk)));
        run.note(`${name}-peak-stride`, strides);
        const modelClips = [...new Set(seen.filter(row => row.uuid === staged.model).map(row => (row.clips.move ?? "").split(" ")[0]))];
        run.note(`${name}-model-move-clips`, modelClips);
        expect(Math.min(...strides), `${motion}: residents must actually walk`).toBeGreaterThan(0.2);
        if (motion === "running") {
          expect(Math.min(...strides), "running is the long stride").toBeGreaterThan(0.65);
          expect(modelClips.some(clip => /(^|\.)run$/.test(clip)), `the model plays its run clip: ${modelClips}`).toBe(true);
        } else {
          expect(modelClips.some(clip => /(^|\.)run$/.test(clip)), `walking does not play the run clip: ${modelClips}`).toBe(false);
        }
      }
      clips.push({ motion, kind: moving ? "gait" : "motion", ...taken, props,
        expected: { skin: expected, model: expected, doing: result.doing }, seen: seen.slice(-2) });
      if (!moving) {
        // Close-ups for review: each resident from its outer front quarter, a sleeper from above the bed.
        const rows = await client.run(SEEN, { uuids, ground: true });
        for (const [which, row] of rows.entries()) {
          const tag = which === 0 ? "skin" : "winefox";
          // The animal stands on the resident's right (east) for herding and petting: film those from the west.
          const outer = motion === "herding" || motion === "petting" ? -1 : which === 0 ? 1 : -1;
          if (motion === "sleeping") {
            await aim({ x: row.x + outer * 1.6, y: row.y + 2.6, z: row.z + 0.7 }, { x: row.x, y: row.y + 0.3, z: row.z + 0.7 }, 60);
          } else {
            await aim({ x: row.x + outer * 2.1, y: row.y + 1.9, z: row.z - 2.1 }, { x: row.x, y: row.y + 0.8, z: row.z }, 50);
          }
          const close = await film(`${name}-${tag}`, 3, [1.5]);
          clips.push({ motion, kind: "motion", ...close, props: `${props}, ${tag} close-up`,
            expected: { [tag]: expected }, seen: [row] });
        }
      }
      writeIndex(run.dir, clips);
    }

    // Fleeing: the lineup joins a colony and each is struck by a zombie that keeps after it; the colony's fear
    // urge sends them running, and the running walk is what shows the motion.
    if (wanted("fleeing")) {
      const name = `${String(MOTIONS.length + 3).padStart(2, "0")}-fleeing`;
      const fled = await server.run(FLEE, { ...staged });
      run.note("flee-setup", fled);
      await aim({ x: o.x + 2, y: o.y + 3, z: o.z - 7 }, { x: o.x + 2, y: o.y + 0.8, z: o.z + 0.5 }, 60);
      await expect.poll(async () => (await client.run(SEEN, { uuids })).map(row => row.motion),
        { timeout: 30_000, message: "fleeing: client motion" }).toEqual(["fleeing", "fleeing"])
        .catch(async error => {
          throw new Error(`${error}\nserver: ${JSON.stringify(await server.run(PROBE, { uuids }))}`);
        });
      const seen: Seen[] = [];
      // The camera keeps alongside them as they run, from the north, a little ahead.
      const taken = await film(name, 5, [1.0, 2.5, 4.0], async () => {
        const rows = await client.run(SEEN, { uuids });
        seen.push(...rows);
        const at = { x: (rows[0].x + rows[1].x) / 2, y: (rows[0].y + rows[1].y) / 2, z: (rows[0].z + rows[1].z) / 2 };
        await camera.set(client, { position: { x: at.x - 2, y: at.y + 2.6, z: at.z - 6.5 },
          ...cameraLookingAt({ x: at.x - 2, y: at.y + 2.6, z: at.z - 6.5 }, { x: at.x - 0.5, y: at.y + 0.9, z: at.z }), fov: 60 });
      });
      const fleeing = seen.filter(row => row.motion === "fleeing");
      run.note(`${name}-strides`, fleeing.map(row => row.walk));
      expect(uuids.every(uuid => fleeing.some(row => row.uuid === uuid && row.walk > 0.3)),
        "both residents run while fleeing").toBe(true);
      clips.push({ motion: "fleeing", kind: "motion", ...taken, props: "a husk each, struck and chased, colony fear",
        expected: { skin: "fleeing", model: "fleeing", doing: "folkways_core:walking toward folkways_vanilla:fleeing" },
        seen: seen.slice(-2) });
      writeIndex(run.dir, clips);
      await server.run(FLEE_END, { ...staged });
    }
    await server.run(STAGE, { ...staged, motion: "relaxing" }); // park the lineup, quiet, away from the shore
    if (!wanted("fishing")) return;

    // Fishing: real residents take the fishing work from painted zones on a shore; nothing about it is staged.
    const fish = await server.run(FISH_SETUP, { origin: o });
    run.note("fishing-scene", fish);
    const s = fish.shore;
    const fishers = fish.fishers;
    const samples: Fisher[] = [];
    const clientSamples: Seen[] = [];
    const casting = await (async () => {
      const deadline = Date.now() + 180_000;
      let rows = await server.run(FISH_READ, { uuids: fishers });
      while (Date.now() < deadline && !rows.every(row => row.cast)) {
        await new Promise(resolve => setTimeout(resolve, 500));
        rows = await server.run(FISH_READ, { uuids: fishers });
      }
      return rows;
    })();
    run.note("fishing-first-cast", casting);
    expect(casting.some(row => row.cast), `a resident began fishing: ${JSON.stringify(casting)}`).toBe(true);
    const sample = async () => {
      const rows = (await server.run(FISH_READ, { uuids: fishers })).filter(row => row.cast);
      samples.push(...rows);
      if (rows.length) clientSamples.push(...await client.run(SEEN, { uuids: rows.map(row => row.uuid) }));
    };
    const fishingClips: Array<{ name: string; taken: { video: string; stills: string[] } }> = [];
    await aim({ x: s.x + 1, y: s.y + 4.5, z: s.z + 12 }, { x: s.x, y: s.y, z: s.z }, 60);
    fishingClips.push({ name: "shore-wide", taken: await film("24-fishing-shore-wide", 12, [2, 6, 10], sample) });
    let next = 25;
    for (const caster of casting.filter(row => row.cast)) {
      const tag = caster.look.includes("winefox") ? "winefox" : "skin";
      const c = caster.cast!;
      const float = { x: c[0] + 0.5, y: c[1] + 0.9, z: c[2] + 0.5 };
      const length = Math.hypot(float.x - caster.x, float.z - caster.z);
      const along = { x: (float.x - caster.x) / length, z: (float.z - caster.z) / length };
      const across = { x: -along.z, z: along.x };
      const middle = { x: (caster.x + float.x) / 2, y: caster.y + 0.5, z: (caster.z + float.z) / 2 };
      // Over the shoulder: behind and beside the fisher, looking along the line to the float.
      await aim({ x: caster.x - along.x * 2.4 + across.x * 1.3, y: caster.y + 2.3, z: caster.z - along.z * 2.4 + across.z * 1.3 },
        middle, 60);
      fishingClips.push({ name: `${tag}-over-shoulder`,
        taken: await film(`${next++}-fishing-${tag}-over-shoulder`, 7, [2, 5], sample) });
      // Square to the line: the stance on dry ground, the rod, the line and the float in one frame.
      await aim({ x: middle.x + across.x * 4.5, y: caster.y + 1.8, z: middle.z + across.z * 4.5 }, middle, 60);
      fishingClips.push({ name: `${tag}-side`, taken: await film(`${next++}-fishing-${tag}-side`, 7, [2, 5], sample) });
    }
    writeFileSync(path.join(run.dir, "fishing-samples.json"), JSON.stringify({ server: samples, client: clientSamples }, null, 2));
    expect(samples.length, "fishers were sampled while casting").toBeGreaterThan(5);
    for (const row of samples) {
      expect(row.feetFluid, `fisher's feet stay dry: ${JSON.stringify(row)}`).toBe("minecraft:empty");
      expect(row.headFluid, `fisher's head stays dry: ${JSON.stringify(row)}`).toBe("minecraft:empty");
      expect(row.castFluid, `float lands in water: ${JSON.stringify(row)}`).toMatch(/water/);
      expect(row.castOpenAbove, `float sits on an open surface: ${JSON.stringify(row)}`).toBe(true);
      expect(row.castDistance, `cast reaches past the shore: ${JSON.stringify(row)}`).toBeGreaterThanOrEqual(2.5);
    }
    const casts = clientSamples.filter(row => row.cast);
    expect(casts.length, "the client sees the cast line").toBeGreaterThan(0);
    expect(casts.filter(row => row.motion !== "fishing"), "a casting resident shows the fishing motion").toEqual([]);
    const looks = [...new Set(samples.map(row => row.look))];
    run.note("fishing-looks", looks);
    for (const { name, taken } of fishingClips) {
      clips.push({ motion: "fishing", kind: "fishing", ...taken, props: `real fishing work, ${name}`,
        expected: { doing: "folkways_vanilla:fishing" }, seen: [] });
    }
    writeIndex(run.dir, clips, {
      fishing: { looks,
        casts: [...new Set(samples.map(row => `${row.look} at ${row.x.toFixed(1)},${row.y.toFixed(1)},${row.z.toFixed(1)}`
          + ` -> ${row.cast!.join(",")} (${row.castDistance.toFixed(2)} blocks)`))] },
    });
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    if (existsSync(path.join(run.dir, "motions.json"))) {
      await info.attach("motions-index", { path: path.join(run.dir, "motions.json"), contentType: "application/json" });
    }
    await pair?.teardown(info);
  }
});

async function waitUntil(at: number, watch?: () => Promise<void>) {
  do {
    if (watch) await watch();
    const left = at - Date.now();
    if (left <= 0) return;
    await new Promise(resolve => setTimeout(resolve, Math.min(left, 400)));
  } while (Date.now() < at);
}

function writeIndex(dir: string, clips: Clip[], extra: Record<string, unknown> = {}) {
  mkdirSync(dir, { recursive: true });
  const motions: Record<string, unknown> = {};
  for (const clip of clips) {
    const key = clip.kind === "fishing" ? "fishing (real work)" : clip.motion;
    const entry = { video: clip.video, stills: clip.stills, props: clip.props, expected: clip.expected, seen: clip.seen };
    const previous = motions[key];
    motions[key] = previous ? [...(Array.isArray(previous) ? previous : [previous]), entry] : entry;
  }
  writeFileSync(path.join(dir, "motions.json"), JSON.stringify({ lineup: "skin (alex_wide) on the left, Wine Fox on the right",
    motions, ...extra }, null, 2));
}
