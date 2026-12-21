import { defineTask, javaTask, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import { sleepMs } from "./promo-kit";

type Tube = { x: number; y: number; z: number };
type Rider = { resident: string; seat: string };

// The pair split from the middle of the catwalk, turn north through the open fronts and face out again.
// Run the short walk on server ticks so both residents keep their stride while the camera moves independently.
const BOARDING = defineTask<{ action: "stage" | "walk" | "check"; tubes?: Tube[]; crew?: Rider[] }, Rider[]>({
  name: "folkways.promo.sortie-boarding", side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.vanilla.droppod.DropPodEntity",
      "io.github.izakyl.folkways.vanilla.person.PersonBody",
      "io.github.izakyl.folkways.vanilla.person.ResidentEntity",
      "net.minecraft.core.BlockPos",
      "net.minecraft.world.phys.Vec3",
      "net.neoforged.neoforge.common.NeoForge",
      "net.neoforged.neoforge.event.tick.ServerTickEvent",
    ],
    body: `
var level = ctx.server().overworld();
var args = Args.of(ctx);
var action = args.string("action");
var out = new ArrayList<Object>();
if (action.equals("stage")) {
    for (var raw : args.list("tubes")) {
        var tube = (Map<?, ?>) raw;
        var cell = new BlockPos(((Number) tube.get("x")).intValue(), ((Number) tube.get("y")).intValue() + 2,
            ((Number) tube.get("z")).intValue());
        var pod = DropPodEntity.at(level, cell).orElseThrow();
        var rider = PersonBody.RESIDENT.get().create(level);
        int side = out.isEmpty() ? 1 : -1;
        rider.moveTo(Vec3.atBottomCenterOf(cell).add(side * 1.5, 0, 1), side * 90, 0);
        rider.setYHeadRot(side * 90);
        rider.setYBodyRot(side * 90);
        rider.setNoAi(true);
        level.addFreshEntity(rider);
        out.add(Map.of("resident", rider.getUUID().toString(), "seat", pod.getUUID().toString()));
    }
    return out;
}
int index = 0;
for (var raw : args.list("crew")) {
    var pair = (Map<?, ?>) raw;
    var rider = (ResidentEntity) level.getEntity(UUID.fromString((String) pair.get("resident")));
    var pod = (DropPodEntity) level.getEntity(UUID.fromString((String) pair.get("seat")));
    if (action.equals("check")) {
        if (pod.getFirstPassenger() == rider) out.add(pair);
        continue;
    }
    var from = rider.position();
    var door = pod.position().add(0, 0, 1);
    int side = index == 0 ? 1 : -1;
    long start = level.getGameTime() + index++ * 3;
    var walk = new java.util.function.Consumer<ServerTickEvent.Post>() {
        @Override
        public void accept(ServerTickEvent.Post event) {
            int t = (int) (level.getGameTime() - start);
            if (t <= 0 || t > 29) return;
            if (t <= 12) {
                rider.setPos(from.lerp(door, t / 12.0));
            } else if (t <= 21) {
                rider.setPos(door.lerp(pod.position().add(0, pod.cabinFloor(0), 0), (t - 12) / 9.0));
            }
            float yaw = side * (90 + 90 * Math.clamp((t - 9) / 6f, 0f, 1f)
                - 180 * Math.clamp((t - 21) / 8f, 0f, 1f));
            rider.setYRot(yaw);
            rider.setYHeadRot(yaw);
            rider.setYBodyRot(yaw);
            if (t == 21) rider.startRiding(pod, true);
            if (t == 29) {
                // Aboard, their own minds take over again: they have a fight to join once they land.
                rider.setNoAi(false);
                NeoForge.EVENT_BUS.unregister(this);
            }
        }
    };
    NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, walk);
}
return out;`,
  }),
});

export function stageCrew(server: MinecraftServer, tubes: Tube[]) {
  return server.run(BOARDING, { action: "stage", tubes });
}

export async function boardCrew(server: MinecraftServer, crew: Rider[]) {
  await server.run(BOARDING, { action: "walk", crew });
  await sleepMs(1600);
  const seated = await server.run(BOARDING, { action: "check", crew });
  if (seated.length !== 2) throw new Error(`Only ${seated.length} of two residents boarded their pods`);
}
