package io.github.izakyl.folkways.core.work.support;

import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.resident.api.ResidentKinds;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.ToolNeed;
import io.github.izakyl.folkways.core.work.api.ToolPolicy;
import io.github.izakyl.folkways.core.work.api.ToolUse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.ItemAbilities;

public final class Tools {

    private record Shared(ResourceLocation vocation, ItemSpec goods) {
    }

    private static volatile Map<ToolNeed, Shared> suppliedTools =
        Map.of();

    public static synchronized void shared(ResourceLocation vocation, ToolNeed need, ItemSpec goods) {
        Map<ToolNeed, Shared> next =
            new LinkedHashMap<>(suppliedTools);
        next.put(Objects.requireNonNull(need), new Shared(Objects.requireNonNull(vocation), Objects.requireNonNull(goods)));
        suppliedTools = Map.copyOf(next);
    }

    public static Optional<ItemSpec> shared(ToolNeed need) {
        return Optional.ofNullable(suppliedTools.get(need)).map(Shared::goods);
    }

    public static List<ItemSpec> sharedGoods() {
        return suppliedTools.values().stream().map(Shared::goods).distinct().toList();
    }

    public static List<ItemSpec> sharedGoods(ResourceLocation vocation) {
        return suppliedTools.values().stream().filter(tool -> tool.vocation().equals(vocation))
            .map(Shared::goods).distinct().toList();
    }

    // A task-owned tool is reserved for its declared family, even if it also inherits a generic shovel or sword tag.
    public static boolean sharedItem(ItemStack stack) {
        return !stack.isEmpty() && suppliedTools.values().stream()
            .anyMatch(tool -> Goods.matches(stack, tool.goods()));
    }

    // Planning may schedule a missing shared tool only when its physical delivery is a declared prerequisite.
    public static boolean canPrepare(ResourceLocation kind, NodeSpec spec, List<ItemStack> held,
            ToolPolicy rules) {
        if (ResidentKinds.barehanded(kind, spec.vocation())) {
            return true;
        }
        for (ToolUse use : spec.tools()) {
            if (!use.required() || from(held, use.need()).isPresent()) {
                continue;
            }
            var goods = shared(use.need()).orElse(null);
            if (goods == null || Goods.members(goods).stream()
                    .noneMatch(item -> rules.allows(spec.vocation(), item)) || spec.needs().stream().noneMatch(need ->
                    need.carried() && need.count() > 0 && need.spec().equals(goods))) {
                return false;
            }
        }
        return true;
    }

    private Tools() {
    }

    public static boolean answers(ItemStack stack, ToolNeed need) {
        if (!(need instanceof ToolNeed.None) && sharedItem(stack) && shared(need)
                .filter(goods -> io.github.izakyl.folkways.core.item.api.Goods.matches(stack, goods)).isEmpty()) {
            return false;
        }
        if (need instanceof ToolNeed.None) {
            return true;
        }
        if (stack.isEmpty()) {
            return false;
        }
        if (need instanceof ToolNeed.Ability use) {
            return stack.canPerformAction(use.ability());
        }
        if (need instanceof ToolNeed.SuitableFor block) {
            return suitable(stack, block.state());
        }
        return need instanceof ToolNeed.Tagged tagged && stack.is(tagged.tag());
    }

    private static boolean suitable(ItemStack stack, BlockState state) {
        if (state.requiresCorrectToolForDrops()) {
            return stack.isCorrectToolForDrops(state);
        }
        return state.is(BlockTags.MINEABLE_WITH_PICKAXE) && stack.canPerformAction(ItemAbilities.PICKAXE_DIG)
            || state.is(BlockTags.MINEABLE_WITH_AXE) && stack.canPerformAction(ItemAbilities.AXE_DIG)
            || state.is(BlockTags.MINEABLE_WITH_SHOVEL) && stack.canPerformAction(ItemAbilities.SHOVEL_DIG)
            || state.is(BlockTags.MINEABLE_WITH_HOE) && stack.canPerformAction(ItemAbilities.HOE_DIG);
    }

    // Whether what is held answers every tool the work asks for, or this kind works its trade barehanded.
    public static boolean equipped(ResourceLocation kind, NodeSpec spec, List<ItemStack> held) {
        if (ResidentKinds.barehanded(kind, spec.vocation())) {
            return true;
        }
        for (ToolUse use : spec.tools()) {
            if (use.required() && from(held, use.need()).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    public static Optional<ItemStack> from(List<ItemStack> held, ToolNeed need) {
        if (need instanceof ToolNeed.None) {
            return Optional.of(ItemStack.EMPTY);
        }
        for (ItemStack stack : held) {
            if (answers(stack, need)) {
                return Optional.of(stack);
            }
        }
        return Optional.empty();
    }
}
