import { defineTask, javaTask } from "@izakyl/blockwright-minecraft";

// The cold open's fight on the plain: the pods' crew as an armed squad, the husks waiting where the pods come down,
// and a record of who hit what, so the take proves the fight is the squad's and the sentry's own.

/**
 * Takes the two residents into the colony as one squad, a sword for the first and an axe for the second, and lets their
 * own minds take over. Run it once they are in the tubes: before that they would sit down for a rest on the catwalk.
 */
export const ENLIST = defineTask<{ colony: string; crew: string[] }, { squad: string }>({
  name: "folkways.promo.sortie-landing-enlist", side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.colony.api.Claimed",
      "io.github.izakyl.folkways.core.colony.api.Colonies",
      "io.github.izakyl.folkways.core.command.combat.group.UnitGroups",
      "io.github.izakyl.folkways.core.item.api.ItemSpec",
      "io.github.izakyl.folkways.core.resident.api.Body",
      "io.github.izakyl.folkways.vanilla.combat.weapon.LoadoutProfile",
      "io.github.izakyl.folkways.vanilla.combat.weapon.LoadoutProfiles",
      "io.github.izakyl.folkways.vanilla.person.PersonContent",
      "io.github.izakyl.folkways.vanilla.person.ResidentEntity",
      "net.minecraft.world.entity.EquipmentSlot",
      "net.minecraft.world.entity.ai.attributes.Attributes",
      "net.minecraft.world.item.ItemStack",
      "net.minecraft.world.item.Items",
    ],
    body: `
var level = ctx.server().overworld();
var args = Args.of(ctx);
var colony = Colonies.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
var profiles = LoadoutProfiles.of(colony);
var bodies = new ArrayList<Body>();
for (var raw : args.list("crew")) {
    var body = (ResidentEntity) level.getEntity(UUID.fromString((String) raw));
    var weapon = bodies.isEmpty() ? Items.IRON_SWORD : Items.IRON_AXE;
    colony.hold(PersonContent.ID, Claimed.Entity.of(body)).orElseThrow();
    body.joinColony(colony.id());
    colony.entered(body);
    var profile = profiles.create("sortie " + bodies.size());
    profiles.add(profile.id(), LoadoutProfile.Entry.weapon(ItemSpec.of(weapon)));
    profiles.assign(List.of(body.id()), Optional.of(profile.id()));
    body.pack().insert(new ItemStack(weapon));
    body.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
    body.setHealth(200);
    body.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
    body.setNoAi(false);
    bodies.add(body);
}
return Map.of("squad", UnitGroups.of(colony).form(bodies).id().toString());`,
  }),
});

/** Stands husks on the plain, each at x, z with its health, held still until the first pod is down. */
export const FOES = defineTask<{ at: number[][]; face: number[] }, string[]>({
  name: "folkways.promo.sortie-landing-foes", side: "server",
  source: javaTask({
    imports: [
      "net.minecraft.world.entity.EntityType",
      "net.minecraft.world.entity.ai.attributes.Attributes",
      "net.minecraft.world.level.levelgen.Heightmap",
    ],
    body: `
var level = ctx.server().overworld();
var args = Args.of(ctx);
var face = args.list("face");
var out = new ArrayList<String>();
for (var raw : args.list("at")) {
    var spot = (List<?>) raw;
    int x = ((Number) spot.get(0)).intValue(), z = ((Number) spot.get(1)).intValue();
    var foe = EntityType.HUSK.create(level);
    foe.setBaby(false);
    float yaw = (float) Math.toDegrees(Math.atan2(x - ((Number) face.get(0)).doubleValue(),
        ((Number) face.get(1)).doubleValue() - z));
    foe.moveTo(x + .5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + .5, yaw, 0);
    foe.setYHeadRot(yaw);
    foe.setYBodyRot(yaw);
    foe.setPersistenceRequired();
    foe.getAttribute(Attributes.MAX_HEALTH).setBaseValue(((Number) spot.get(2)).doubleValue());
    foe.setHealth(foe.getMaxHealth());
    foe.setNoAi(true);
    foe.addTag("sortie_foe");
    level.addFreshEntity(foe);
    out.add(foe.getUUID().toString());
}
return out;`,
  }),
});

/**
 * Follows the drop on the server's ticks. The husks wake when the first pod is down, the squad's attack-move goes out
 * once both residents have stepped off, and every landing, hit and death is noted with its wall-clock time.
 */
export const WATCH = defineTask<{ colony: string; crew: string[]; foes: string[]; point: number[] }, boolean>({
  name: "folkways.promo.sortie-landing-watch", side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.colony.api.Colonies",
      "io.github.izakyl.folkways.core.command.combat.group.UnitGroups",
      "io.github.izakyl.folkways.core.resident.api.Body",
      "io.github.izakyl.folkways.core.world.api.WorldPos",
      "io.github.izakyl.folkways.vanilla.droppod.DropPodEntity",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.registries.BuiltInRegistries",
      "net.minecraft.world.entity.LivingEntity",
      "net.minecraft.world.entity.Mob",
      "net.neoforged.neoforge.common.NeoForge",
      "net.neoforged.neoforge.event.entity.living.LivingDamageEvent",
      "net.neoforged.neoforge.event.entity.living.LivingDeathEvent",
      "net.neoforged.neoforge.event.tick.ServerTickEvent",
    ],
    body: `
var level = ctx.server().overworld();
var args = Args.of(ctx);
var colony = Colonies.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
var crew = args.list("crew").stream().map(id -> (Mob) level.getEntity(UUID.fromString((String) id))).toList();
var foes = args.list("foes").stream().map(id -> (Mob) level.getEntity(UUID.fromString((String) id))).toList();
var spot = args.list("point").stream().map(v -> ((Number) v).intValue()).toList();
var log = Collections.synchronizedList(new ArrayList<Object>());
System.getProperties().put("folkways.promo.sortie-landing", log);
java.util.function.BiFunction<net.minecraft.world.damagesource.DamageSource, LivingEntity, Map<String, Object>> row =
    (source, victim) -> {
        var by = source.getEntity();
        return Map.of("at", System.currentTimeMillis(), "source", source.getMsgId(),
            "by", by == null ? "" : crew.contains(by) ? "resident-" + crew.indexOf(by)
                : BuiltInRegistries.ENTITY_TYPE.getKey(by.getType()).toString(),
            "victim", foes.contains(victim) ? "foe-" + foes.indexOf(victim) : crew.contains(victim)
                ? "resident-" + crew.indexOf(victim) : victim.getType().toShortString());
    };
java.util.function.Consumer<LivingDamageEvent.Post> hit = event -> {
    if (!foes.contains(event.getEntity()) && !crew.contains(event.getEntity())) return;
    var noted = new LinkedHashMap<String, Object>(row.apply(event.getSource(), event.getEntity()));
    noted.put("event", "hit"); noted.put("damage", event.getNewDamage());
    log.add(noted);
};
java.util.function.Consumer<LivingDeathEvent> death = event -> {
    if (!foes.contains(event.getEntity()) && !crew.contains(event.getEntity())) return;
    var noted = new LinkedHashMap<String, Object>(row.apply(event.getSource(), event.getEntity()));
    noted.put("event", "death");
    log.add(noted);
};
boolean[] seen = new boolean[4];
java.util.function.Consumer<ServerTickEvent.Post> step = event -> {
    for (int i = 0; i < 2; i++) {
        if (!seen[i] && crew.get(i).getVehicle() instanceof DropPodEntity pod && pod.landed()) {
            seen[i] = true;
            log.add(Map.of("event", "landed-" + i, "at", System.currentTimeMillis()));
        }
    }
    if ((seen[0] || seen[1]) && !seen[2]) {
        seen[2] = true;
        foes.forEach(foe -> foe.setNoAi(false));
    }
    if (seen[0] && seen[1] && !seen[3] && crew.stream().noneMatch(Mob::isPassenger)) {
        seen[3] = true;
        var people = crew.stream().map(mob -> (Body) mob).toList();
        String result;
        try {
            result = String.valueOf(UnitGroups.of(colony).commandSelectionPoints(people, List.of(
                WorldPos.of(level, new BlockPos(spot.get(0), level.getHeight(
                    net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spot.get(0), spot.get(1)),
                    spot.get(1)))), -1, true));
        } catch (RuntimeException e) {
            result = e.toString();
        }
        log.add(Map.of("event", "attack-order", "at", System.currentTimeMillis(), "result", result));
    }
};
NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Post.class, hit);
NeoForge.EVENT_BUS.addListener(LivingDeathEvent.class, death);
NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, step);
return true;`,
  }),
});

export type LandingEvent = { event: string; at: number; by?: string; victim?: string; source?: string; damage?: number };

/** What {@link WATCH} has noted so far. */
export const LANDING_LOG = defineTask<void, LandingEvent[]>({
  name: "folkways.promo.sortie-landing-log", side: "server",
  source: javaTask({ body: `
var log = (List<?>) System.getProperties().get("folkways.promo.sortie-landing");
synchronized (log) { return new ArrayList<Object>(log); }` }),
});
