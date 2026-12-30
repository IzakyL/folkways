import { defineTask, javaTask, tick, world, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import { MARK_MEMBERS, runColonyTask } from "../../shared/colony/colony-tasks";
import type { Vec } from "../../shared/colony/colony-founding";
import { commandPos } from "../../shared/harness/bw-helpers";

const RISE = 6;

/** Origin is the garden's ground-floor feet height; the cabin deck is one block below it.
 * The take builds its own landings beside the shaft. Only this five-by-five shaft is assembled here.
 * After delegation, ordinary colony errands decide every call, passenger and destination.
 */
export async function buildElevator(
  server: MinecraftServer, player: string, colony_id: string, origin: Vec,
) {
  const at = (x: number, y: number, z: number): Vec => ({ x: origin.x + x, y: origin.y + y, z: origin.z + z });
  const deck = at(-2, -1, -6);
  const cabin = (x: number, y: number, z: number): Vec => ({ x: deck.x + x, y: deck.y + y, z: deck.z + z });
  const pulley = cabin(2, 13, 2);
  // Put both real contact faces on the rear (south) edge, behind the passengers and timber frame.
  // Their unchanged local Y keeps the cabin feet aligned with the two existing landings.
  const contacts = [0, RISE].map(rise => cabin(2, 3 + rise, 5));
  // A permanent timber tower surrounds the moving cabin. Leave both west landings open;
  // all framing is outside the glued five-by-five column or above the cabin's highest roof.
  const fixed = async (x: number, y: number, z: number, xx: number, yy: number, zz: number, block: string) =>
    world.command(server, `fill ${commandPos(at(x, y, z))} ${commandPos(at(xx, yy, zz))} ${block}`);
  for (const x of [-3, 3]) for (const z of [-1]) {
    await fixed(x, -1, z, x, 12, z, "minecraft:stripped_spruce_log[axis=y]");
    await fixed(x, -1, z, x, 0, z, "minecraft:cut_sandstone");
  }
  for (const y of [5, 9]) {
    await fixed(-3, y, -1, 3, y, -1, "minecraft:stripped_spruce_log[axis=x]");
  }
  // The upper floor needs a second approach as well as the west doorway. This
  // fixed north apron lies outside the glued cabin and its entire vertical sweep.
  // It lets boarders and returning diners pass without blocking each other.
  await fixed(-5, 5, -7, 2, 5, -7, "minecraft:spruce_planks");
  // Rear service enclosure sits beyond the cabin's z=-2 swept boundary. Its dark cheeks recess
  // the fixed contacts without crossing the west entrances or entering the moving glue volume.
  await fixed(-1, 0, 0, 1, 9, 0, "minecraft:dark_oak_planks");
  for (const x of [-1, 1]) await fixed(x, 0, -1, x, 9, -1, "minecraft:stripped_spruce_log[axis=y]");
  // Machinery cabinet: the pulley and rope stay exposed in the centre bay.
  await fixed(-2, 11, -5, -1, 11, -3, "minecraft:dark_oak_planks");
  await fixed(-2, 12, -5, -2, 12, -3, "minecraft:dark_oak_planks");
  for (const z of [-5, -3]) await fixed(-1, 12, z, -1, 12, z, "minecraft:dark_oak_planks");
  await fixed(-3, 13, -7, 3, 13, -1, "minecraft:weathered_cut_copper");
  await fixed(-2, 14, -6, 2, 14, -2, "minecraft:weathered_cut_copper_slab[type=bottom]");
  const commands = [
    `fill ${commandPos(cabin(0, 0, 0))} ${commandPos(cabin(4, 0, 4))} minecraft:spruce_planks`,
    // Copper covers the rear and side frame. The front-centre, including the standing cabin floor, stays open to the camera.
    `fill ${commandPos(cabin(0, 4, 3))} ${commandPos(cabin(4, 4, 4))} minecraft:weathered_cut_copper`,
    `fill ${commandPos(cabin(0, 4, 0))} ${commandPos(cabin(0, 4, 2))} minecraft:weathered_cut_copper`,
    `fill ${commandPos(cabin(4, 4, 0))} ${commandPos(cabin(4, 4, 2))} minecraft:weathered_cut_copper`,
    `setblock ${commandPos(cabin(1, 3, 4))} minecraft:lantern[hanging=true]`,
    // The moving contact belongs to the rear centre post; its small timber hood hangs under
    // the roof above head height, hiding its front texture without consuming a walking doorway.
    `fill ${commandPos(cabin(2, 1, 4))} ${commandPos(cabin(2, 2, 4))} minecraft:stripped_spruce_log[axis=y]`,
    `setblock ${commandPos(cabin(2, 3, 3))} minecraft:dark_oak_planks`,
    `setblock ${commandPos(cabin(2, 3, 4))} create:redstone_contact[facing=south]`,
    `setblock ${commandPos(pulley)} create:elevator_pulley[facing=north]`,
    `setblock ${commandPos(cabin(1, 13, 2))} create:creative_motor[facing=east]`,
  ];
  for (const x of [0, 4]) for (const z of [0, 4]) {
    commands.push(`fill ${commandPos(cabin(x, 1, z))} ${commandPos(cabin(x, 3, z))} minecraft:stripped_spruce_log[axis=y]`);
  }
  for (const contact of contacts) commands.push(`setblock ${commandPos(contact)} create:elevator_contact[facing=north]`);
  for (const command of commands) await world.command(server, command);
  const glue = await runColonyTask(server, ASSEMBLE, { origin });
  await tick.sprint(server, 60);
  // Configure the initialized motor through Create's own scroll behaviour and kinetic propagation.
  const power = await runColonyTask(server, POWER, { origin });
  await tick.sprint(server, 20);
  const assembly = await runColonyTask(server, ASSEMBLE, { origin, click: true });
  await tick.sprint(server, 60);
  const delegated = await runColonyTask(server, MARK_MEMBERS, { player, colony_id, cells: [pulley.x, pulley.y, pulley.z] });
  let state = await readElevator(server, colony_id, origin);
  for (let attempt = 0; attempt < 6 && (state.floors.length !== 2 || state.capacity < 1 || !state.controller); attempt++) {
    await tick.sprint(server, 20);
    state = await readElevator(server, colony_id, origin);
  }
  const expectedFloors = contacts.map(contact => contact.y);
  // Create deliberately reports getSpeed()==0 while Minecraft ticks are frozen. Sprint restores
  // that freeze, so verify the real kinetic network's stored speed without advancing the scene.
  const powered = state.powered || state.frozen && state.pulleyTheoreticalSpeed !== 0 && !state.overstressed;
  if (state.floors.length !== 2 || state.capacity < 1 || !powered || !state.controller
      || !expectedFloors.every(y => state.floors.some((floor: any) => floor.y === y))) {
    throw new Error(`Cookery elevator did not expose two powered, delegated landings and usable standing places: ${JSON.stringify(state)}`);
  }
  return {
    deck, pulley, motor: cabin(1, 13, 2), contacts, rise: RISE,
    feetHeights: [origin.y, origin.y + RISE],
    shaft: { min: deck, max: cabin(4, 12, 4) },
    glue, power, assembly, delegated, state,
  };
}

/** Read verified standing places on the real Create cabin; nearby landings and dining chairs are excluded. */
export async function readElevator(server: MinecraftServer, colony_id: string, origin: Vec) {
  return runColonyTask(server, STATUS, { colony_id, origin });
}

const ASSEMBLE = defineTask<Record<string, any>, Record<string, any>>({
  name: "folkways.promo.cookery-elevator-assemble", side: "server", timeoutMs: 20_000,
  source: javaTask({
    imports: ["com.simibubi.create.content.contraptions.glue.SuperGlueEntity",
      "com.simibubi.create.content.contraptions.elevator.ElevatorPulleyBlockEntity", "net.minecraft.core.BlockPos"],
    body: `
var args=Args.of(ctx);var o=args.requireObject("origin").raw();var level=ctx.server().overworld();
var deck=new BlockPos(((Number)o.get("x")).intValue()-2,((Number)o.get("y")).intValue()-1,((Number)o.get("z")).intValue()-6);
if(args.flag("click",false)){
 if(!(level.getBlockEntity(deck.offset(2,13,2)) instanceof ElevatorPulleyBlockEntity pulley))throw new IllegalStateException("Cookery elevator pulley is missing");
 pulley.clicked();
 return Sync.stamp(Map.of("clicked",true,"speed",pulley.getSpeed(),"assemblyError",String.valueOf(pulley.getLastAssemblyException())));
}
if(!level.addFreshEntity(new SuperGlueEntity(level,SuperGlueEntity.span(deck,deck.offset(4,4,4)))))throw new IllegalStateException("Cookery elevator glue could not be installed");
return Sync.stamp(Map.of("glued",true));`,
  }),
});

const POWER = defineTask<Record<string, any>, Record<string, any>>({
  name: "folkways.promo.cookery-elevator-power", side: "server", timeoutMs: 20_000,
  source: javaTask({
    imports: ["com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity",
      "com.simibubi.create.content.contraptions.elevator.ElevatorPulleyBlockEntity", "net.minecraft.core.BlockPos"],
    body: `
var o=Args.of(ctx).requireObject("origin").raw();var level=ctx.server().overworld();
var pulleyPos=new BlockPos(((Number)o.get("x")).intValue(),((Number)o.get("y")).intValue()+12,((Number)o.get("z")).intValue()-4);
if(!(level.getBlockEntity(pulleyPos.west()) instanceof CreativeMotorBlockEntity motor)||motor.generatedSpeed==null)
 throw new IllegalStateException("Cookery elevator motor has not initialized");
motor.generatedSpeed.setValue(64);
motor.updateGeneratedRotation();
var pulley=(ElevatorPulleyBlockEntity)level.getBlockEntity(pulleyPos);
return Sync.stamp(Map.of("motor",motor.getBlockState().toString(),"generatedSpeed",motor.getGeneratedSpeed(),
 "motorSpeed",motor.getSpeed(),"pulleySpeed",pulley.getSpeed(),"overstressed",pulley.isOverStressed(),
 "motorTheoreticalSpeed",motor.getTheoreticalSpeed(),"pulleyTheoreticalSpeed",pulley.getTheoreticalSpeed(),
 "frozen",level.tickRateManager().isFrozen()));`,
  }),
});

const STATUS = defineTask<Record<string, any>, Record<string, any>>({
  name: "folkways.promo.cookery-elevator-state", side: "server", timeoutMs: 20_000,
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.shell.create.elevator.CreateElevatorNetwork",
      "io.github.izakyl.folkways.core.shell.create.elevator.ElevatorRef", "io.github.izakyl.folkways.vanilla.create.elevator.ElevatorDispatch",
      "io.github.izakyl.folkways.core.colony.api.Colonies", "io.github.izakyl.folkways.core.resident.api.Bodies",
      "com.simibubi.create.content.contraptions.elevator.ElevatorPulleyBlockEntity", "net.minecraft.core.BlockPos"],
    body: `
var args=Args.of(ctx);var o=args.requireObject("origin").raw();var level=ctx.server().overworld();
var pos=new BlockPos(((Number)o.get("x")).intValue(),((Number)o.get("y")).intValue()+12,((Number)o.get("z")).intValue()-4);
var ref=new ElevatorRef(level.dimension(),pos);var network=new CreateElevatorNetwork();var found=network.inspect(ctx.server(),ref);
var out=new LinkedHashMap<String,Object>();out.put("pulley",point(pos));out.put("frozen",level.tickRateManager().isFrozen());
if(level.getBlockEntity(pos) instanceof ElevatorPulleyBlockEntity pulley){
 out.put("speed",pulley.getSpeed());out.put("overstressed",pulley.isOverStressed());out.put("pulleyTheoreticalSpeed",pulley.getTheoreticalSpeed());
 out.put("pulleyState",pulley.getBlockState().toString());
}
if(level.getBlockEntity(pos.west()) instanceof com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity motor){
 out.put("motorSpeed",motor.getSpeed());out.put("motorTheoreticalSpeed",motor.getTheoreticalSpeed());out.put("generatedSpeed",motor.getGeneratedSpeed());out.put("motorState",motor.getBlockState().toString());
}
if(found.isEmpty()){
 out.put("error","no assembled elevator");out.put("powered",false);out.put("controller",false);
 if(level.getBlockEntity(pos) instanceof ElevatorPulleyBlockEntity pulley){
  out.put("speed",pulley.getSpeed());out.put("assemblyError",String.valueOf(pulley.getLastAssemblyException()));
 }
 out.put("floors",List.of());out.put("capacity",0);out.put("free",0);out.put("passengers",List.of());out.put("placeOccupants",List.of());out.put("people",List.of());out.put("contactY",0);
 return Sync.stamp(out);
}
var v=found.get();var colony=Colonies.of(ctx.server(),UUID.fromString(args.string("colony_id"))).orElseThrow();
var controller=ElevatorDispatch.controller(ctx.server(),colony.id(),ref);
out.put("vehicle",v.vehicle().toString());out.put("powered",v.powered());out.put("contactY",v.contactY());
out.put("stopped",v.stoppedAt().orElse(Integer.MIN_VALUE));out.put("capacity",v.places().size());out.put("free",v.freePlaces().size());out.put("controller",controller.isPresent());
out.put("floors",v.floors().stream().map(floor->Map.of("y",floor.y(),"cells",floor.platform().cells().stream().map(cell->point(cell.cell())).toList())).toList());
var placeOccupants=new ArrayList<Object>();
var passengers=new ArrayList<Object>();var people=new ArrayList<Object>();
for(var resident:colony.residents()){
 var entity=level.getEntity(resident.id());if(!(entity instanceof net.minecraft.world.entity.Mob body))continue;
 var place=network.placeOf(ctx.server(),ref,body);
 String request=controller.map(control->control.status(body.getUUID()).toString()).orElse("unclaimed");
 // placeOf verifies physical support inside this cabin. A live journey also rules out a
 // bystander on the stationary landing; dining chairs are separate native mounts.
 boolean aboard=place.filter(v.places()::contains).isPresent()&&!body.isPassenger()
  &&(request.equals("RIDING")||request.equals("ALIGHTING"));
 boolean dining=body instanceof io.github.izakyl.folkways.vanilla.person.ResidentEntity person&&person.leisureMotion().equals("dining");
 var one=new LinkedHashMap<String,Object>();one.put("uuid",body.getUUID().toString());
 one.put("x",body.getX());one.put("y",body.getY());one.put("z",body.getZ());
 one.put("inLift",aboard);one.put("seatedAtTable",dining&&body.isPassenger());one.put("place",aboard?place.orElseThrow():-1);
 one.put("doing",Bodies.of(body).flatMap(foundBody->foundBody.doing()).map(Object::toString).orElse("idle"));
 one.put("request",request);
 people.add(one);
 if(aboard){passengers.add(one);placeOccupants.add(Map.of("place",place.orElseThrow(),"uuid",body.getUUID().toString()));}
}
out.put("placeOccupants",placeOccupants);
out.put("people",people);out.put("passengers",passengers);
return Sync.stamp(out);`,
    members: `static Map<String,Integer> point(BlockPos p){return Map.of("x",p.getX(),"y",p.getY(),"z",p.getZ());}`,
  }),
});
