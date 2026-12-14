import { expect, test } from "@playwright/test";
import { defineTask, javaTask, screen, tick, world } from "@izakyl/blockwright-minecraft";
import { cameraLookingAt } from "@izakyl/blockwright-minecraft/internal";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { runColonyTask } from "../shared/colony/colony-tasks";
import { foundPromoColonyFast, admitPromoSettlersFast, setMaintainDemandsFast } from "./fast-setup";
import { SCENE, FLIGHT, START } from "./sky-ship";
import {
  cinematicWorld, hideHud, launchPromoPair, promoClip, PROMO_SKY_CONFIG, setFov, sleepMs, take, writeLook,
  type PromoPair,
} from "./promo-kit";
import { shaderEvidence } from "../shared/capture/shaders";
import { tryCommand, frames, safeAction } from "../shared/harness/bw-helpers";

// Above the forested hills south of spawn in the promo-sky world; nothing stands above y=117 on this course,
// and the keel hangs 8 below the deck.
const ORIGIN = { x: -60, y: 128, z: 40 };
const at = (x: number, y: number, z: number) => ({ x: ORIGIN.x + x, y: ORIGIN.y + y, z: ORIGIN.z + z });
const SECONDS = 32;
// Fast enough that the whole ship, bowsprit to stern, sails through the frame within the clip.
const SPEED = 3.0;
// Close beside the ship's course, just above the deck and well inside the book's 32-block card range: the bow
// enters on the left as the clip opens and the stern leaves on the right before it ends.
const CAMERA = { x: 55, y: 10, z: 21 };
const AIM = { x: 51, y: 1, z: 0 };
const SAMPLES = 15;
// What a resident is up to, as the WORK task reports it: leisure does not count as a job.
const LEISURE = new Set(["idle", "folkways_core:walking", "folkways_core:waiting", "folkways_vanilla:eating", "folkways_vanilla:sleeping"]);
const RESIDENTS = 12;
const WARMUP_TICKS = 200;

test("a sky ship carries a working colony past a fixed camera", async ({}, testInfo) => {
  const run = take("airship");
  let pair: PromoPair | undefined;
  try {
    pair = await launchPromoPair("airship", { config: PROMO_SKY_CONFIG });
    const { server, client, clientInstance } = pair;
    const player = (await waitForGroundedPlayer(server)).name;
    await tryCommand(server, `op ${player}`);
    await cinematicWorld(server);
    await world.command(server, "time set 10000");
    await world.command(server, `gamemode creative ${player}`);
    await world.command(server, "forceload add -112 0 112 112");
    const scene = await runColonyTask(server, SCENE, { origin: ORIGIN });
    run.note("scene", scene);
    await world.command(server, `tp ${player} ${ORIGIN.x} ${ORIGIN.y + 1} ${ORIGIN.z + 1}`);
    const members = scene.members as Array<{x:number;y:number;z:number}>;
    await world.command(server, `item replace entity ${player} weapon.mainhand with folkways_core:colony_book`);
    const founded = await foundPromoColonyFast(server, player, members);
    const colony_id = founded.colony_id;
    await admitPromoSettlersFast(server, player, colony_id, RESIDENTS);
    run.note("crew", await runColonyTask(server, CREW, { colony_id, origin: ORIGIN }));
    await setMaintainDemandsFast(server, player, [
      { at: at(21, 3, 2), item: "minecraft:oak_planks", count: 256 },
      { at: at(1, 1, -6), item: "minecraft:cooked_beef", count: 256 },
      { at: at(21, 3, 3), item: "minecraft:stick", count: 128 },
    ]);
    // The book stays in hand through the shot, so each resident near the camera carries their card.
    await world.command(server, `execute if items entity ${player} weapon.mainhand folkways_core:colony_book`);
    await world.command(server, `gamemode spectator ${player}`);
    await world.command(server, `sable assemble area ${ORIGIN.x - 25} ${ORIGIN.y - 10} ${ORIGIN.z - 10} ${ORIGIN.x + 36} ${ORIGIN.y + 9} ${ORIGIN.z + 10}`);
    run.note("flight", await runColonyTask(server, FLIGHT, { colony_id, speed: SPEED }));
    await tick.sprint(server, WARMUP_TICKS);
    run.note("warmup", await runColonyTask(server, WORK, { colony_id }));
    const eye = at(CAMERA.x, CAMERA.y, CAMERA.z);
    const aim = at(AIM.x, AIM.y, AIM.z);
    const look = cameraLookingAt(eye, aim);
    await world.command(server, `tp ${player} ${eye.x} ${eye.y} ${eye.z} ${look.yaw} ${look.pitch}`);
    await safeAction(() => screen.dismiss(client));
    await hideHud(client);
    await setFov(client, 55);
    await writeLook(client, look);
    await safeAction(() => frames(client, 30));
    await sleepMs(4000);
    const samples: any[] = [];
    const gates = await promoClip(run, client, server, "01-airship", {
      subject: "Close beside its course, a wooden sky ship with a levitite keel sails through the frame bow first in warm afternoon light; the book in hand floats a card over each resident as they harvest wheat, fish from a deck pond, shear sheep, craft and cook under a striped awning and carry goods to the bow",
      worldState: {
        colony_id,
        camera: { eye, aim, ...look },
        motion: "unpaused Sable physics with a cinematic velocity controller",
      },
      seconds: SECONDS,
      during: async () => {
        await runColonyTask(server, START, {});
        for (let i = 0; i < SAMPLES; i++) {
          await sleepMs(2000);
          samples.push(await runColonyTask(server, WORK, { colony_id }));
        }
      },
    });
    run.note("shot", { ...gates, samples });
    run.note("shaders", shaderEvidence(clientInstance));
    expect(samples.every(s => s.aboard === RESIDENTS), "all residents must remain on the moving structure").toBe(true);
    expect(samples.at(-1).x - samples[0].x, "the ship must actually traverse the shot").toBeGreaterThan(60);
    expect(samples.some(s => s.wheat > 0), "farmers must harvest real crops aboard").toBe(true);
    expect(samples.at(-1).wood, "production must continue during flight").toBeGreaterThan(samples[0].wood);
    expect(samples.some(s => s.planks > 0), "residents must produce and deliver planks aboard").toBe(true);
    expect(samples.some(s => s.workers.some((w: any) => w.doing !== "idle")), "visible residents must do real colony work").toBe(true);
    const jobs = new Set(samples.flatMap(s => s.workers.map((w: any) => job(w.doing))).filter(j => !LEISURE.has(j)));
    run.note("jobs", [...jobs]);
    expect(jobs.size, `residents must spread over several trades, saw ${[...jobs].join(", ")}`).toBeGreaterThanOrEqual(4);
  } catch (error) {
    pair?.failing(error);
    run.note("failure", String(error));
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});


// "Doing[what=folkways_core:walking, toward=Optional[folkways_vanilla:crafting], ...]" is walking toward crafting: the job is crafting.
function job(doing: string) {
  const toward = /toward=Optional\[([^\]]+)\]/.exec(doing)?.[1];
  return toward ?? /what=([^,\]]+)/.exec(doing)?.[1] ?? doing;
}

const CREW = defineTask<Record<string, any>, Record<string, any>>({
  name: "folkways.promo.airship-crew",
  side: "server",
  timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.front.engine.colony.*",
      "io.github.izakyl.folkways.core.resident.api.Bodies",
      "io.github.izakyl.folkways.core.vocation.api.Vocations",
      "io.github.izakyl.folkways.core.work.api.*",
      "io.github.izakyl.folkways.core.plan.api.*",
      "io.github.izakyl.folkways.core.world.api.*",
      "io.github.izakyl.folkways.core.item.api.*",
      "net.minecraft.server.MinecraftServer",
      "net.minecraft.core.BlockPos",
      "net.minecraft.resources.ResourceLocation",
      "net.minecraft.world.item.*",
    ],
    body: `
var server=ctx.server();var level=server.overworld();var args=Args.of(ctx);
var colony=ColonyGround.of(server,UUID.fromString(args.string("colony_id"))).orElseThrow();
var o=(Map<?,?>)args.value("origin");int x=((Number)o.get("x")).intValue(),y=((Number)o.get("y")).intValue(),z=((Number)o.get("z")).intValue();
ZoneDrafts.zone(level,colony,ResourceLocation.parse("folkways_vanilla:farm"),new BlockPos(x-10,y,z+2),new BlockPos(x-5,y,z+5),
  ColonySettings.empty().with("crop",new ColonySettings.Value.Choice(ResourceLocation.parse("minecraft:wheat")))).orElseThrow();
ZoneDrafts.zone(level,colony,ResourceLocation.parse("folkways_vanilla:pasture"),new BlockPos(x+4,y,z+2),new BlockPos(x+9,y,z+7),
  ColonySettings.empty().with("animal",new ColonySettings.Value.Choice(ResourceLocation.parse("minecraft:sheep")))
  .with("target",new ColonySettings.Value.Count(8))).orElseThrow();
// one spot per fisher, each on its own side of the pond, so all three cast at once and their cards stay apart
for(int[] spot:new int[][]{{-3,5},{-1,3},{2,5}})
  ZoneDrafts.zone(level,colony,ResourceLocation.parse("folkways_vanilla:fish"),new BlockPos(x+spot[0],y,z+spot[1]),new BlockPos(x+spot[0],y,z+spot[1]),ColonySettings.empty()).orElseThrow();
// each trade starts at its own post, spread along the deck from stern to bow
String[] roles={"farming","farming","herding","herding","fishing","fishing","fishing","crafting","crafting","crafting","hauling","hauling"};
double[][] posts={{-9,0},{-6,0},{5,4},{8,4},{-3,5},{-1,3},{2,5},{-6,-3},{-4,-3},{0,-3},{-11,-2},{15,0}};
int i=0;var crew=new ArrayList<Object>();
for(var resident:colony.residents()) {
  var entity=level.getEntity(resident.id());var body=Bodies.of(entity).orElseThrow();
  int index=i++;String role=roles[index%roles.length];
  for(var vocation:Vocations.all()) body.licences().trade(vocation).ifPresent(trade->
    body.licences().allow(trade,vocation.id().getPath().equals(role)||vocation.id().getPath().equals("hauling")));
  body.pack().insert(new ItemStack(Items.BREAD,8));
  if(role.equals("farming")){body.pack().insert(new ItemStack(Items.IRON_HOE));body.pack().insert(new ItemStack(Items.WHEAT_SEEDS,64));}
  if(role.equals("herding")){body.pack().insert(new ItemStack(Items.SHEARS));body.pack().insert(new ItemStack(Items.WHEAT,32));}
  if(role.equals("fishing"))body.pack().insert(new ItemStack(Items.FISHING_ROD));
  var post=posts[index%posts.length];
  entity.teleportTo(x+post[0]+0.5,y+1.1,z+post[1]+0.5);
  crew.add(Map.of("id",resident.id().toString(),"role",role));
}
return Sync.stamp(Map.of("ok",true,"crew",crew));
`,
  }),
});

const WORK = defineTask<Record<string, any>, Record<string, any>>({
  name: "folkways.promo.airship-work",
  side: "server",
  timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "dev.ryanhcode.sable.api.sublevel.SubLevelContainer",
      "io.github.izakyl.folkways.core.front.engine.colony.ColonyGround",
      "io.github.izakyl.folkways.core.resident.api.Bodies",
      "io.github.izakyl.folkways.core.world.api.*",
      "io.github.izakyl.folkways.core.item.api.*",
      "net.minecraft.server.MinecraftServer",
      "net.minecraft.resources.ResourceLocation",
      "net.minecraft.world.Container",
      "net.minecraft.world.item.Items",
    ],
    body: `
var server=ctx.server();var level=server.overworld();var args=Args.of(ctx);
var colony=ColonyGround.of(server,UUID.fromString(args.string("colony_id"))).orElseThrow();
dev.ryanhcode.sable.sublevel.ServerSubLevel sub=null;
for(var candidate:SubLevelContainer.getContainer(level).getAllSubLevels())
  if(candidate instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel ship&&ship.getUserDataTag()!=null&&ship.getUserDataTag().getBoolean("filmActor"))sub=ship;
int aboard=0,planks=0,sticks=0,cooked=0,wheat=0;var workers=new ArrayList<Object>();
for(var resident:colony.residents()){
  var entity=level.getEntity(resident.id());if(entity==null)continue;
  var body=Bodies.of(entity).orElseThrow();var pos=WorldSpaces.at(entity);
  wheat+=body.pack().count(Items.WHEAT);
  if(pos.realm() instanceof Realm.Frame frame&&frame.structure().equals(sub.getUniqueId()))aboard++;
  workers.add(Map.of("id",resident.id().toString(),"at",pos.toString(),
    "doing",body.doing().map(Object::toString).orElse("idle"),
    "pack",body.pack().contents().stream().map(Object::toString).toList()));
}
for(var view:colony.views(server))for(var pos:view.blocks(ResourceLocation.parse("folkways_vanilla:store")))if(level.getBlockEntity(pos) instanceof Container chest)
  for(int i=0;i<chest.getContainerSize();i++){var stack=chest.getItem(i);if(stack.is(Items.OAK_PLANKS))planks+=stack.getCount();if(stack.is(Items.STICK))sticks+=stack.getCount();if(stack.is(Items.COOKED_BEEF))cooked+=stack.getCount();if(stack.is(Items.WHEAT))wheat+=stack.getCount();}
var said=new LinkedHashMap<String,Object>();
said.put("ok",true);said.put("aboard",aboard);said.put("workers",workers);said.put("planks",planks);said.put("sticks",sticks);
said.put("wood",planks+sticks/2);said.put("cooked",cooked);said.put("wheat",wheat);
said.put("x",sub.logicalPose().position().x());said.put("y",sub.logicalPose().position().y());
return said;
`,
  }),
});
