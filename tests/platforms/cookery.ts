import { platform } from "../shared/harness/platform.ts";
import { java, serverTick } from "./java.ts";

// Fabric Cookery 1.0.1 predates the mill, steamer and multi-output board recipes.
export const earlyKitchen = ["fabric1201", "fabric1211"].includes(platform());

export const kitchenLessons = earlyKitchen
  ? ["cookery_orders", "cookery_tools", "cookery_heat", "cookery_spit", "cookery_pots", "cookery_equipment"]
  : ["cookery_orders", "cookery_tools", "cookery_heat", "cookery_millstone", "cookery_spit", "cookery_steamer",
    "cookery_pots", "cookery_rice", "cookery_equipment", "cookery_tray", "cookery_teapot", "cookery_chain"];

export const boardOrders = earlyKitchen ? {
  first: { input: "minecraft:porkchop", output: "kaleidoscope_cookery:raw_pork_belly" },
  second: { input: "minecraft:beef", output: "kaleidoscope_cookery:raw_cow_offal" },
  servings: 2, cuts: 4, bones: 0,
} : {
  first: { input: "kaleidoscope_cookery:raw_dough", output: "kaleidoscope_cookery:raw_noodles" },
  second: { input: "minecraft:chicken", output: "kaleidoscope_cookery:raw_cut_small_meats" },
  servings: 3, cuts: 5, bones: 1,
};

// Fabric events have no unregister operation. Keep a single delegate per task and detach it on stop.
export const kitchenTick = earlyKitchen ? {
  event: "net.minecraft.server.MinecraftServer",
  guard: "",
  register: `if (!subscribed) {
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (listener != null) listener.accept(server);
        });
        subscribed = true;
    }`,
  unregister: "listener = null;",
} : {
  event: serverTick.event,
  guard: serverTick.guard,
  register: `${java.eventBus}.addListener(${serverTick.registration}, listener);`,
  unregister: `${java.eventBus}.unregister(listener); listener = null;`,
};
