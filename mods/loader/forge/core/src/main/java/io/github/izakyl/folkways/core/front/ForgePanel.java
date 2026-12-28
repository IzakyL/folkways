package io.github.izakyl.folkways.core.front;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.ForgeSites;
import io.github.izakyl.folkways.core.colony.api.Settlements;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import io.github.izakyl.folkways.core.front.api.ui.PanelSession;
import io.github.izakyl.folkways.core.front.engine.authority.ColonyAuthority;
import io.github.izakyl.folkways.core.front.engine.net.FolkwaysUiNetworkEvents;
import io.github.izakyl.folkways.core.front.engine.operation.SettingsDraft;
import io.github.izakyl.folkways.core.front.ui.UiRegistrations;
import io.github.izakyl.folkways.core.front.ui.screen.ColonyShell;
import io.github.izakyl.folkways.core.front.ui.screen.PageKinds;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.Participations;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.resident.internal.FolkwaysAttachments;
import io.github.izakyl.folkways.core.vocation.api.Keenness;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickItem;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class ForgePanel {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
        ResourceLocation.fromNamespaceAndPath(FolkwaysCoreMod.ID, "book"), () -> "1", "1"::equals, "1"::equals);
    static final UUID NONE = new UUID(0, 0);
    static final int PAGE_SIZE = 4;

    private static final List<BiPredicate<Level, BlockPos>> MARK_TARGETS = new CopyOnWriteArrayList<>();
    private static final List<BiPredicate<Level, BlockPos>> USE_TARGETS = new CopyOnWriteArrayList<>();

    private ForgePanel() {
    }

    // Panel-founded colonies have no settlement radius. Route their marks through the shared claim system.
    public static boolean markChosenColony(ServerPlayer player, BlockPos pos) {
        var chosen = CurrentColony.of(player);
        if (chosen.isEmpty() || !chosen.get().kept(ForgeSites.SITES).isEmpty()) {
            return false;
        }
        ColonyAuthority.forColony(player, chosen.get().id(), Optional.of(pos))
            .ifPresent(authority -> FolkwaysUiNetworkEvents.toggleColonyMember(player, authority));
        return true;
    }

    public static void install(IEventBus bus) {
        bus.addListener(PageKinds::registerUi);
        bus.addListener((FMLLoadCompleteEvent event) -> event.enqueueWork(UiRegistrations::gather));
        MinecraftForge.EVENT_BUS.addListener(ForgePanel::use);
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) {
                PanelSession.tick(event.getServer());
            }
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                PanelSession.forget(player);
                SettingsDraft.left(player);
            }
        });
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            PanelSession.stop(event.getServer());
            SettingsDraft.stopped();
        });
        CHANNEL.messageBuilder(View.class, 0, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(View::write).decoder(View::read)
            .consumerMainThread((view, context) -> BookScreen.show(view)).add();
        CHANNEL.messageBuilder(Request.class, 1, NetworkDirection.PLAY_TO_SERVER)
            .encoder(Request::write).decoder(Request::read)
            .consumerMainThread((request, context) -> handle(context.get().getSender(), request)).add();
    }

    public static void markTarget(BiPredicate<Level, BlockPos> target) {
        MARK_TARGETS.add(target);
    }

    public static void useTarget(BiPredicate<Level, BlockPos> target) {
        USE_TARGETS.add(target);
    }

    // Let Forge dispatch the actual interaction to the same block handlers as an unbound book.
    // The crosshair only chooses the input path. The server rechecks every change.
    public static boolean handles(Player player, HitResult hit, boolean use) {
        if (!player.getMainHandItem().is(FolkwaysCoreMod.COLONY_BOOK.get())) {
            return false;
        }
        if (hit == null || hit.getType() == HitResult.Type.MISS) {
            return use && player.isShiftKeyDown();
        }
        if (!(hit instanceof BlockHitResult block)) {
            return false;
        }
        Level level = player.level();
        BlockPos pos = block.getBlockPos();
        if (!level.hasChunkAt(pos)) {
            return false;
        }
        var entity = level.getBlockEntity(pos);
        if (entity instanceof ChestBlockEntity || entity instanceof BarrelBlockEntity) {
            return !use || !player.getOffhandItem().isEmpty();
        }
        return (use ? USE_TARGETS : MARK_TARGETS).stream().anyMatch(target -> target.test(level, pos));
    }

    private static void use(RightClickItem event) {
        if (!event.getEntity().isShiftKeyDown() || event.getHand() != InteractionHand.MAIN_HAND
            || !event.getItemStack().is(FolkwaysCoreMod.COLONY_BOOK.get())) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        if (event.getEntity() instanceof ServerPlayer player) {
            handle(player, new Request(NONE, false, 0, Action.OPEN, player.blockPosition()));
        }
    }

    enum Action {
        OPEN, READ, PANEL, FOUND, SET, CLEAR, MORE, LESS, ALLOW, DENY, PRIORITY
    }

    record Request(UUID colony, boolean workforce, int page, Action action, BlockPos pos, UUID worker,
                   ResourceLocation vocation) {
        Request(UUID colony, boolean workforce, int page, Action action, BlockPos pos) {
            this(colony, workforce, page, action, pos, NONE, Vocations.HAULING);
        }

        Request(View view, Job job, Action action) {
            this(view.colony, true, view.page, action, view.center, job.worker, job.vocation);
        }

        void send() {
            CHANNEL.sendToServer(this);
        }

        void write(FriendlyByteBuf buf) {
            buf.writeUUID(colony).writeBoolean(workforce);
            buf.writeVarInt(page).writeEnum(action).writeBlockPos(pos).writeUUID(worker).writeResourceLocation(vocation);
        }

        static Request read(FriendlyByteBuf buf) {
            return new Request(buf.readUUID(), buf.readBoolean(), buf.readVarInt(), buf.readEnum(Action.class),
                buf.readBlockPos(), buf.readUUID(), buf.readResourceLocation());
        }
    }

    record Storage(BlockPos pos, ItemStack target, boolean available) {
        static Storage read(FriendlyByteBuf buf) {
            return new Storage(buf.readBlockPos(), buf.readItem(), buf.readBoolean());
        }
    }

    record Job(UUID worker, Component name, ResourceLocation vocation, boolean optional, boolean allowed, int priority) {
        static Job read(FriendlyByteBuf buf) {
            return new Job(buf.readUUID(), buf.readComponent(), buf.readResourceLocation(), buf.readBoolean(),
                buf.readBoolean(), buf.readVarInt());
        }
    }

    record View(boolean opening, UUID colony, BlockPos center, boolean workforce, int page, int pages,
                List<Storage> storage, List<Job> jobs, String warning) {
        void write(FriendlyByteBuf buf) {
            buf.writeBoolean(opening);
            buf.writeUUID(colony).writeBlockPos(center).writeBoolean(workforce);
            buf.writeVarInt(page).writeVarInt(pages);
            buf.writeCollection(storage, (out, row) ->
                out.writeBlockPos(row.pos).writeItem(row.target).writeBoolean(row.available));
            buf.writeCollection(jobs, (out, row) -> {
                out.writeUUID(row.worker).writeComponent(row.name).writeResourceLocation(row.vocation);
                out.writeBoolean(row.optional).writeBoolean(row.allowed);
                out.writeVarInt(row.priority);
            });
            buf.writeUtf(warning);
        }

        static View read(FriendlyByteBuf buf) {
            return new View(buf.readBoolean(), buf.readUUID(), buf.readBlockPos(), buf.readBoolean(),
                buf.readVarInt(), buf.readVarInt(), buf.readList(Storage::read), buf.readList(Job::read), buf.readUtf());
        }
    }

    static Component message(String key, Object... args) {
        return Component.translatable("folkways_core.forge." + key, args);
    }

    private static void handle(ServerPlayer player, Request request) {
        if (player == null || player.isSpectator() || !player.mayBuild()
            || !player.getMainHandItem().is(FolkwaysCoreMod.COLONY_BOOK.get())) {
            return;
        }
        if (request.action == Action.PANEL) {
            ColonyShell.open(player);
            return;
        }
        var level = player.serverLevel();
        BlockPos here = player.blockPosition();
        Settlements settlements = Settlements.get(level);
        ForgeSites colony = settlements.nearest(here).orElse(null);
        boolean opening = request.action == Action.OPEN;
        if (!level.mayInteract(player, here) || colony != null && !colony.canManage(player)
            || !opening && !request.colony.equals(colony == null ? NONE : colony.id())) {
            player.displayClientMessage(message("denied"), true);
            return;
        }

        String warning = "";
        if (request.action == Action.FOUND && colony == null && here.equals(request.pos)) {
            colony = settlements.found(player.getUUID(), here).orElse(null);
            if (colony == null) {
                warning = "occupied";
            }
        }
        View view;
        if (colony == null) {
            view = new View(opening, NONE, here, false, 0, 1, List.of(), List.of(), warning);
        } else if (request.workforce) {
            view = workforce(player, colony, request, opening);
        } else {
            view = storage(player, colony, request, opening);
        }
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), view);
    }

    private static int pages(int size) {
        return Math.max(1, (size + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    private static View storage(ServerPlayer player, ForgeSites colony, Request request, boolean opening) {
        var level = player.serverLevel();
        BlockPos pos = request.pos;
        String warning = "";
        ItemStack target = colony.target(pos);
        ItemStack next = switch (request.action) {
            case SET -> player.getOffhandItem();
            case CLEAR -> ItemStack.EMPTY;
            case MORE -> target.copyWithCount(Math.min(target.getMaxStackSize(), target.getCount() + 1));
            case LESS -> target.copyWithCount(Math.max(0, target.getCount() - 1));
            default -> null;
        };
        if (next != null) {
            if (request.action == Action.SET && next.isEmpty()) {
                warning = "offhand";
            } else if (!colony.hasStorage(level, pos) || !level.mayInteract(player, pos)
                || !colony.stock(level, pos, next)) {
                warning = "unmarked";
            }
        }

        var sites = colony.chests();
        int pages = pages(sites.size());
        int page = Math.min(Math.max(0, request.page), pages - 1);
        var rows = sites.stream().skip((long) page * PAGE_SIZE).limit(PAGE_SIZE)
            .map(site -> new Storage(site, colony.target(site), colony.hasStorage(level, site))).toList();
        return new View(opening, colony.id(), colony.center(), false, page, pages, rows, List.of(), warning);
    }

    private static View workforce(ServerPlayer player, ForgeSites colony, Request request, boolean opening) {
        List<Job> rows = new ArrayList<>();
        var workers = FolkwaysAttachments.residents(player.serverLevel(), colony.id()).stream()
            .sorted(Comparator.comparing(Body::id)).toList();
        for (Body worker : workers) {
            var licences = worker.licences();
            for (var vocation : Vocations.all()) {
                var trade = licences.trade(vocation).orElse(null);
                if (trade == null) {
                    continue;
                }
                boolean optional = Participations.between(worker.kind().id(), Stake.vocation(vocation.id())) == Participation.OPTIONAL;
                if (worker.id().equals(request.worker) && vocation.id().equals(request.vocation)) {
                    if (optional && (request.action == Action.ALLOW || request.action == Action.DENY)) {
                        licences.allow(trade, request.action == Action.ALLOW);
                    } else if (request.action == Action.PRIORITY) {
                        var priority = Keenness.ofNumber(licences.keennessOf(trade).number() + 1).orElse(Keenness.FIRST);
                        licences.setKeenness(trade, priority);
                    }
                }
                rows.add(new Job(worker.id(), worker.mob().getDisplayName(), vocation.id(), optional,
                    licences.allows(trade), licences.keennessOf(trade).number()));
            }
        }
        int pages = pages(rows.size());
        int page = Math.min(Math.max(0, request.page), pages - 1);
        int start = page * PAGE_SIZE;
        return new View(opening, colony.id(), colony.center(), true, page, pages, List.of(),
            rows.subList(start, Math.min(rows.size(), start + PAGE_SIZE)), "");
    }
}
