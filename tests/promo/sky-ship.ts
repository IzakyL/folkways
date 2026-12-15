import { defineTask, javaTask, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import type { Vec } from "../shared/colony/colony-founding";
import { admitPromoSettlersFast, setMaintainDemandsFast } from "./fast-setup";
import { REFIT } from "./sky-refit";

const hull = (sortie: boolean) => defineTask<Record<string, any>, Record<string, any>>({
  name: sortie ? "folkways.promo.sortie-hull" : "folkways.promo.airship-scene",
  side: "server",
  timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem",
      "net.minecraft.server.MinecraftServer",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.registries.BuiltInRegistries",
      "net.minecraft.resources.ResourceLocation",
      "net.minecraft.world.entity.EntityType",
      "net.minecraft.world.entity.MobSpawnType",
      "net.minecraft.world.level.block.*",
      "net.minecraft.world.level.block.state.BlockState",
      "net.minecraft.world.level.block.state.properties.*",
      "net.minecraft.core.Direction",
      "net.minecraft.world.Container",
      "net.minecraft.world.item.*",
    ],
    body: `
var level=ctx.server().overworld();
var args=Args.of(ctx); var o=(Map<?,?>)args.value("origin");
var base=new BlockPos(((Number)o.get("x")).intValue(),((Number)o.get("y")).intValue(),((Number)o.get("z")).intValue());
SubLevelPhysicsSystem.require(level).setPaused(true);
var placed=new ArrayList<BlockPos>();
java.util.function.BiConsumer<BlockPos,BlockState> put=(p,s)->{level.setBlock(p,s,3);placed.add(p.immutable());};
java.util.function.BiConsumer<BlockPos,Block> set=(p,b)->put.accept(p,b.defaultBlockState());
// the hull: a keel of levitite under a spruce hull that tapers to the bow and narrows with depth
int DEPTH=8;int[] INSET={0,0,0,1,1,2,3,5,7};
int MINX=-25,MAXX=36,MINY=-10,MAXY=9,Z=10;
java.util.function.IntBinaryOperator hw=(x,d)->{
  if(d<0||d>DEPTH)return -1;
  int bow=26-(int)Math.round(d*1.4),stern=-22+Math.max(0,d-4)*2;
  if(x>bow||x<stern)return -1;
  double w=8;
  if(x>6){double t=(x-6.0)/(bow-6.0+1);w=8*Math.sqrt(Math.max(0,1-t*t));}
  if(x<-19)w=7;
  int r=(int)Math.round(w)-INSET[d];return r<0?-1:r;
};
Block keel=modded("aeronautics:levitite",Blocks.AMETHYST_BLOCK);
for(int d=0;d<=DEPTH;d++)for(int x=-24;x<=28;x++) {
  int w=hw.applyAsInt(x,d);if(w<0)continue;
  for(int z=-w;z<=w;z++) {
    int az=Math.abs(z);
    boolean fore=az<=hw.applyAsInt(x+1,d),aft=az<=hw.applyAsInt(x-1,d),under=az<=hw.applyAsInt(x,d+1);
    // thick enough that each layer of the shell meets the one above it face to face, not only at an edge
    int inner=Math.min(Math.min(hw.applyAsInt(x,d+1),Math.min(hw.applyAsInt(x+1,d),hw.applyAsInt(x-1,d))),
      Math.min(hw.applyAsInt(x+1,d+1),hw.applyAsInt(x-1,d+1)));
    boolean shell=az==w||az>=inner||d==DEPTH;
    if(d>0&&!shell)continue;
    Block b;
    if(d==0)b=az==w||!fore||!aft?Blocks.STRIPPED_DARK_OAK_WOOD:Blocks.SPRUCE_PLANKS;
    else if(d==1)b=Blocks.DARK_OAK_PLANKS;
    else if(d==2)b=az==w&&Math.floorMod(x,4)==0&&x>-18&&x<18?Blocks.GLASS:Blocks.SPRUCE_PLANKS;
    else if(d==3)b=Blocks.STRIPPED_BIRCH_WOOD;
    else if(d>=DEPTH-1)b=keel;
    else b=Blocks.SPRUCE_PLANKS;
    set.accept(base.offset(x,-d,z),b);
  }
}
// lamps behind the portholes
for(int x=-16;x<18;x+=4) {
  int w=hw.applyAsInt(x,2);
  set.accept(base.offset(x,-2,w-1),Blocks.OCHRE_FROGLIGHT);set.accept(base.offset(x,-2,1-w),Blocks.OCHRE_FROGLIGHT);
}
// rail wherever the deck edge shows past the neighbouring columns
for(int x=-22;x<=26;x++) {
  int w=hw.applyAsInt(x,0);if(w<0)continue;
  for(int z=0;z<=w;z++)if(z==w||z>hw.applyAsInt(x+1,0)||z>hw.applyAsInt(x-1,0)) {
    set.accept(base.offset(x,1,z),Blocks.SPRUCE_FENCE);set.accept(base.offset(x,1,-z),Blocks.SPRUCE_FENCE);
  }
}
// forecastle: a raised bow deck from x=18, reached by a short stair, and a bowsprit
for(int x=18;x<=26;x++) {
  int w=hw.applyAsInt(x,0);if(w<0)continue;
  for(int z=-w;z<=w;z++) {
    boolean edge=Math.abs(z)==w||Math.abs(z)>hw.applyAsInt(x+1,0)||x==18;
    if(x==18&&Math.abs(z)<=1) {
      level.setBlock(base.offset(x,1,z),Blocks.AIR.defaultBlockState(),3);
      put.accept(base.offset(x-1,1,z),facing(Blocks.SPRUCE_STAIRS,Direction.EAST));put.accept(base.offset(x,2,z),facing(Blocks.SPRUCE_STAIRS,Direction.EAST));
      continue;
    }
    set.accept(base.offset(x,1,z),edge?Blocks.DARK_OAK_PLANKS:Blocks.SPRUCE_PLANKS);
    set.accept(base.offset(x,2,z),edge?Blocks.STRIPPED_DARK_OAK_WOOD:Blocks.SPRUCE_PLANKS);
    if(edge&&x>18)set.accept(base.offset(x,3,z),Blocks.SPRUCE_FENCE);
  }
}
for(int i=0;i<9;i++) {
  var log=Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS,Direction.Axis.X);
  put.accept(base.offset(26+i,2+i/3,0),log);
  // each step up rests on the log below it, so the spar stays one connected piece
  if(i%3==0&&i>0)put.accept(base.offset(26+i,1+i/3,0),log);
}
set.accept(base.offset(21,3,-3),Blocks.BARREL);set.accept(base.offset(22,3,-3),Blocks.BARREL);set.accept(base.offset(21,4,-3),Blocks.BARREL);
set.accept(base.offset(23,3,-1),Blocks.HAY_BLOCK);
// stern cabin x -22..-13 with a gallery of windows and a railed roof deck
for(int x=-22;x<=-13;x++)for(int z=-7;z<=7;z++) {
  boolean wall=x==-22||x==-13||Math.abs(z)==7;
  if(wall)for(int y=1;y<=4;y++) {
    boolean corner=(x==-22||x==-13)&&Math.abs(z)==7;
    if(x==-13&&Math.abs(z)<=1&&y<=2)continue;
    boolean window=!corner&&(y==2||y==3)&&(Math.abs(z)==7&&Math.floorMod(x,3)==0||x==-22&&Math.floorMod(z,2)==0);
    set.accept(base.offset(x,y,z),corner?Blocks.STRIPPED_DARK_OAK_LOG:window?Blocks.GLASS_PANE:y==4?Blocks.DARK_OAK_PLANKS:Blocks.SPRUCE_PLANKS);
  }
  set.accept(base.offset(x,5,z),wall?Blocks.STRIPPED_DARK_OAK_WOOD:Blocks.SPRUCE_PLANKS);
  if(x==-22||Math.abs(z)==7)set.accept(base.offset(x,6,z),Blocks.DARK_OAK_FENCE);
}
for(int[] c:new int[][]{{-22,-7},{-22,7},{-13,-7},{-13,7}})set.accept(base.offset(c[0],7,c[1]),Blocks.LANTERN);
set.accept(base.offset(-18,6,0),Blocks.CARTOGRAPHY_TABLE);
var members=new ArrayList<Map<String,Integer>>();
java.util.function.Consumer<BlockPos> member=p->members.add(Map.of("x",p.getX(),"y",p.getY(),"z",p.getZ()));
// a row of bunks inside the cabin
Block[] beds={Blocks.RED_BED,Blocks.WHITE_BED,Blocks.YELLOW_BED,Blocks.LIGHT_BLUE_BED};
for(int z=-6;z<=6;z++) {
  var p=base.offset(-20,1,z);Block bed=beds[Math.floorMod(z,beds.length)];
  put.accept(p,bed.defaultBlockState().setValue(BedBlock.FACING,Direction.WEST));
  put.accept(p.west(),bed.defaultBlockState().setValue(BedBlock.FACING,Direction.WEST).setValue(BedBlock.PART,BedPart.HEAD));
  member.accept(p);
}
// stern propellers turned by motors in the hull
Block motor=modded("create:creative_motor",Blocks.AIR),propeller=modded("aeronautics:wooden_propeller",Blocks.AIR);
boolean engine=motor!=Blocks.AIR&&propeller!=Blocks.AIR;
if(engine)for(int z:new int[]{-4,4}) {
  put.accept(base.offset(-22,-3,z),pointing(motor,Direction.WEST));
  put.accept(base.offset(-23,-3,z),pointing(propeller,Direction.WEST));
}
// workshop under a striped awning along the far rail, facing the camera
for(int x=-11;x<=9;x++)for(int z=-7;z<=-4;z++)
  set.accept(base.offset(x,z==-7?5:4,z),Math.floorMod(x,2)==0?Blocks.RED_WOOL:Blocks.WHITE_WOOL);
for(int x:new int[]{-11,-1,9}) {
  for(int y=1;y<=3;y++)set.accept(base.offset(x,y,-4),Blocks.DARK_OAK_FENCE);
  for(int y=x==-1?2:1;y<=4;y++)set.accept(base.offset(x,y,-7),Blocks.DARK_OAK_FENCE);
}
put.accept(base.offset(-10,1,-6),Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING,Direction.UP));
var supplyAt=base.offset(-9,1,-6);put.accept(supplyAt,facing(Blocks.CHEST,Direction.SOUTH));member.accept(supplyAt);
put.accept(base.offset(-8,1,-6),Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING,Direction.UP));
var tableAt=base.offset(-6,1,-6);set.accept(tableAt,Blocks.CRAFTING_TABLE);member.accept(tableAt);
var benchAt=base.offset(-5,1,-6);set.accept(benchAt,Blocks.CRAFTING_TABLE);member.accept(benchAt);
set.accept(base.offset(-4,1,-6),Blocks.FLETCHING_TABLE);
set.accept(base.offset(-3,1,-6),Blocks.CAMPFIRE);
var smokerAt=base.offset(0,1,-6);put.accept(smokerAt,facing(Blocks.SMOKER,Direction.SOUTH));member.accept(smokerAt);
var kitchenAt=base.offset(1,1,-6);put.accept(kitchenAt,facing(Blocks.CHEST,Direction.SOUTH));member.accept(kitchenAt);
put.accept(base.offset(2,1,-6),Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING,Direction.UP));
set.accept(base.offset(3,1,-6),Blocks.GRINDSTONE);
put.accept(base.offset(4,1,-6),facing(Blocks.BLAST_FURNACE,Direction.SOUTH));
put.accept(base.offset(6,1,-6),facing(Blocks.ANVIL,Direction.EAST));
set.accept(base.offset(7,1,-6),Blocks.LOOM);
set.accept(base.offset(8,1,-6),Blocks.BARREL);
for(int x=-10;x<=8;x+=3)set.accept(base.offset(x,1,-7),Blocks.BARREL);
var breadAt=base.offset(-12,1,3);
if (!${sortie}) {
  // wheat plot on the camera side, framed in pale wood, with bread and hay beside it
  for(int x=-11;x<=-4;x++)for(int z=1;z<=6;z++) {
    boolean frame=x==-11||x==-4||z==1||z==6;
    if(frame)set.accept(base.offset(x,0,z),Blocks.STRIPPED_OAK_WOOD);
    else {
      put.accept(base.offset(x,0,z),Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE,7));
      put.accept(base.offset(x,1,z),Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,Math.floorMod(x+z,2)==0?7:2));
    }
  }
  set.accept(base.offset(-11,1,1),Blocks.COMPOSTER);
  set.accept(base.offset(-12,1,6),Blocks.HAY_BLOCK);set.accept(base.offset(-12,2,6),Blocks.HAY_BLOCK);

  // chicken pen before the bow, fenced against the rail with a gap for the herders
  for(int x=3;x<=10;x++)for(int z=1;z<=6;z++) {
    boolean edge=x==3||x==10||z==1;
    if(edge&&!(x==6&&z==1))set.accept(base.offset(x,1,z),Blocks.OAK_FENCE);
  }
  for(int x=4;x<=9;x++)for(int z=2;z<=7;z++)set.accept(base.offset(x,0,z),Blocks.GRASS_BLOCK);
  set.accept(base.offset(9,1,6),Blocks.HAY_BLOCK);
  put.accept(base.offset(4,1,6),Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3));
  // a fishing pond midships on the camera side, sunk into the deck on a plank floor
  for(int x=-3;x<=2;x++)for(int z=3;z<=7;z++) {
    boolean rim=x==-3||x==2||z==3||z==7;
    if(rim)set.accept(base.offset(x,0,z),Blocks.STRIPPED_OAK_WOOD);
    else {set.accept(base.offset(x,-1,z),Blocks.SPRUCE_PLANKS);set.accept(base.offset(x,0,z),Blocks.WATER);}
  }
  set.accept(base.offset(-1,1,5),Blocks.LILY_PAD);
  set.accept(base.offset(2,1,7),Blocks.BARREL);
}
put.accept(breadAt,facing(Blocks.CHEST,Direction.SOUTH));member.accept(breadAt);
// finished goods on the forecastle, the far end from the supply chest at the stern
var planksAt=base.offset(21,3,2);put.accept(planksAt,facing(Blocks.CHEST,Direction.WEST));member.accept(planksAt);
var partsAt=base.offset(21,3,3);put.accept(partsAt,facing(Blocks.CHEST,Direction.WEST));member.accept(partsAt);
// lanterns along both rails and a planter toward the bow
for(int x=-10;x<=16;x+=6) {
  int w=hw.applyAsInt(x,0);
  set.accept(base.offset(x,2,w),Blocks.LANTERN);set.accept(base.offset(x,2,-w),Blocks.LANTERN);
}
Block[] flowers={Blocks.POPPY,Blocks.DANDELION,Blocks.CORNFLOWER,Blocks.ALLIUM,Blocks.AZURE_BLUET};
for(int x=12;x<=16;x++) {
  int w=hw.applyAsInt(x,0)-1;
  set.accept(base.offset(x,1,w),Blocks.MOSS_BLOCK);set.accept(base.offset(x,2,w),flowers[Math.floorMod(x,flowers.length)]);
}
${sortie ? REFIT : ""}
for(var p:placed) {
  var state=level.getBlockState(p);
  if(state.getBlock() instanceof FenceBlock||state.getBlock() instanceof StairBlock) {
    var shaped=Block.updateFromNeighbourShapes(state,level,p);
    if(shaped!=state)level.setBlock(p,shaped,2);
  }
}
var supply=(Container)level.getBlockEntity(supplyAt);
for(int i=0;i<8;i++) supply.setItem(i,new ItemStack(Items.OAK_LOG,64));
supply.setItem(8,new ItemStack(Items.BEEF,64));supply.setItem(9,new ItemStack(Items.COAL,64));
supply.setItem(10,new ItemStack(Items.WHEAT_SEEDS,64));supply.setItem(11,new ItemStack(Items.WHEAT_SEEDS,64));
((Container)level.getBlockEntity(smokerAt)).setItem(1,new ItemStack(Items.COAL,64));
for(int i=0;i<6;i++)((Container)level.getBlockEntity(breadAt)).setItem(i,new ItemStack(Items.BREAD,64));
int sheep=0;
DyeColor[] fleeces={DyeColor.WHITE,DyeColor.BROWN,DyeColor.LIGHT_GRAY,DyeColor.WHITE};
for(int i=0;!${sortie} && i<fleeces.length;i++) {
  var one=EntityType.SHEEP.spawn(level,base.offset(5+(i%2)*3,1,3+(i/2)*3),MobSpawnType.COMMAND);
  if(one!=null){one.setColor(fleeces[i]);sheep++;}
}
var connected=new HashSet<BlockPos>();var queue=new ArrayDeque<BlockPos>();
connected.add(base);queue.add(base);
while(!queue.isEmpty()) {
  var pos=queue.removeFirst();
  for(var dir:Direction.values()) {
    var next=pos.relative(dir);var rel=next.subtract(base);
    if(rel.getX()<MINX||rel.getX()>MAXX||rel.getY()<MINY||rel.getY()>MAXY||Math.abs(rel.getZ())>Z)continue;
    if(!level.isEmptyBlock(next)&&connected.add(next))queue.add(next);
  }
}
int detached=0;
for(var pos:BlockPos.betweenClosed(base.offset(MINX,MINY,-Z),base.offset(MAXX,MAXY,Z)))
  if(!level.isEmptyBlock(pos)&&!connected.contains(pos)){level.setBlock(pos,Blocks.AIR.defaultBlockState(),3);detached++;}
return Sync.stamp(Map.of("ok",true,"members",members,"keel",BuiltInRegistries.BLOCK.getKey(keel).toString(),
  "engine",engine,"sheep",sheep,"detached_removed",detached));
`,
    members: `
static BlockState facing(Block block,Direction dir) {
  return block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,dir);
}
static BlockState pointing(Block block,Direction dir) {
  return block.defaultBlockState().setValue(BlockStateProperties.FACING,dir);
}
static Block modded(String id,Block fallback) {
  var block=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
  return block==Blocks.AIR?fallback:block;
}
`,
  }),
});

export const SCENE = hull(false);
export const SORTIE_SCENE = hull(true);

// The galley is stocked by the crew in the workshop. The order follows the hull on assembly.
export async function stageDeckHands(server: MinecraftServer, player: string, colony_id: string, origin: Vec) {
  await admitPromoSettlersFast(server, player, colony_id, 6);
  await server.run(POSTS, { colony_id, origin });
  // The forecastle lockers give way to the gun deck, so the workshop only keeps the galley stocked.
  await setMaintainDemandsFast(server, player, [
    { at: { x: origin.x + 1, y: origin.y + 1, z: origin.z - 6 }, item: "minecraft:cooked_beef", count: 64 },
  ]);
}

const POSTS = defineTask<{ colony_id: string; origin: Vec }, number>({
  name: "folkways.promo.sortie-posts", side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.colony.api.Colonies",
      "io.github.izakyl.folkways.core.resident.api.Bodies",
      "net.minecraft.world.item.ItemStack",
      "net.minecraft.world.item.Items",
    ],
    body: `
var args = Args.of(ctx);
var colony = Colonies.of(ctx.server(), UUID.fromString(args.string("colony_id"))).orElseThrow();
var origin = args.vec3("origin");
int[][] posts = {{-10,-3}, {-6,-3}, {-1,-3}, {3,1}, {9,0}, {15,-1}};
int index = 0;
for (var resident : colony.residents()) {
    var entity = ctx.server().overworld().getEntity(resident.id());
    var body = Bodies.of(entity).orElseThrow();
    body.pack().setItem(0, new ItemStack(Items.BREAD, 8));
    var post = posts[index++ % posts.length];
    var at = origin.add(post[0] + .5, 1.05, post[1] + .5);
    entity.teleportTo(at.x, at.y, at.z);
}
return index;
`,
  }),
});

export const FLIGHT = defineTask<Record<string, any>, Record<string, any>>({
  name: "folkways.promo.airship-flight",
  side: "server",
  timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "dev.ryanhcode.sable.api.sublevel.SubLevelContainer",
      "dev.ryanhcode.sable.sublevel.ServerSubLevel",
      "dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem",
      "dev.ryanhcode.sable.neoforge.event.ForgeSablePrePhysicsTickEvent",
      "net.neoforged.neoforge.common.NeoForge",
      "net.minecraft.server.MinecraftServer",
      "org.joml.Vector3d",
    ],
    body: `
var level=ctx.server().overworld();
ServerSubLevel sub=null;long biggest=0;
for(var candidate:SubLevelContainer.getContainer(level).getAllSubLevels()){
  var b=candidate.getPlot().getBoundingBox();long size=(long)(b.maxX()-b.minX()+1)*(b.maxY()-b.minY()+1)*(b.maxZ()-b.minZ()+1);
  if(size>biggest){biggest=size;sub=(ServerSubLevel)candidate;}
}
final ServerSubLevel ship=sub;
double speed=Args.of(ctx).number("speed");
// The cinematic altitude: where the hull was assembled, unless the take asks for another.
if(sub.getUserDataTag()==null)sub.setUserDataTag(new net.minecraft.nbt.CompoundTag());
sub.getUserDataTag().putDouble("filmHeight",Args.of(ctx).value("height")!=null?Args.of(ctx).number("height"):sub.logicalPose().position().y());
sub.getUserDataTag().putBoolean("filmActor",true);
NeoForge.EVENT_BUS.addListener((ForgeSablePrePhysicsTickEvent event)->{
  if(event.getPhysicsSystem().getLevel()!=level||ship.isRemoved())return;
  var handle=event.getPhysicsSystem().getPhysicsHandle(ship);if(handle==null||!handle.isValid())return;
  double vx=ship.getUserDataTag().getBoolean("filmMoving")?speed:0.0;
  var velocity=new Vector3d(vx,Math.clamp((ship.getUserDataTag().getDouble("filmHeight")-ship.logicalPose().position().y())*.8,-3,3),0);
  velocity.sub(handle.getLinearVelocity());
  // For the overhead take the helm drives both horizontal axes. Keep the cinematic height and attitude lock.
  if (ship.getUserDataTag().getBoolean("helmFlight")) {
    velocity.x = 0;
    velocity.z = 0;
  } else if (ship.getUserDataTag().contains("filmGoX")) {
    // Between shots the take may move the hull to its next station, easing in at up to six blocks a second.
    var at=ship.logicalPose().position();
    var want=new Vector3d(ship.getUserDataTag().getDouble("filmGoX")-at.x(),0,ship.getUserDataTag().getDouble("filmGoZ")-at.z());
    double gap=want.length();
    if(gap>1e-3)want.mul(Math.min(6,gap*.6)/gap);
    velocity.x=want.x-handle.getLinearVelocity().x();
    velocity.z=want.z-handle.getLinearVelocity().z();
  }
  // Level the hull: recoil, bomb release and the winch load would otherwise leave it tilted.
  var q=ship.logicalPose().orientation();
  double sign=q.w()<0?-2.0:2.0;
  var upright=new Vector3d(-q.x()*sign,-q.y()*sign,-q.z()*sign).mul(1.5);
  handle.addLinearAndAngularVelocity(velocity,upright.sub(new Vector3d(handle.getAngularVelocity())));
});
SubLevelPhysicsSystem.require(level).setPaused(false);
return Sync.stamp(Map.of("ok",true,"structure",sub.getUniqueId().toString(),"height",sub.getUserDataTag().getDouble("filmHeight"),"physics_paused",false));
`,
  }),
});
export const START = defineTask<Record<string, any>, Record<string, any>>({
  name: "folkways.promo.airship-start",
  side: "server",
  timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "dev.ryanhcode.sable.api.sublevel.SubLevelContainer",
      "dev.ryanhcode.sable.sublevel.ServerSubLevel",
      "net.minecraft.server.MinecraftServer",
    ],
    body: `
var level=ctx.server().overworld();
ServerSubLevel sub=null;
for(var candidate:SubLevelContainer.getContainer(level).getAllSubLevels())
  if(candidate instanceof ServerSubLevel ship&&ship.getUserDataTag()!=null&&ship.getUserDataTag().getBoolean("filmActor"))sub=ship;
sub.getUserDataTag().putBoolean("filmMoving",true);return Sync.stamp(Map.of("ok",true));
`,
  }),
});
