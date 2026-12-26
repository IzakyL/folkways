package io.github.izakyl.folkways.core.work.api;

import io.github.izakyl.folkways.core.base.PlatformEvent;
import java.util.List;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** What a node's work actually gave when a body finished it: the items the work handed over, as they came, before
 * they were stowed. Reported once per finished node, for statistics and diagnostics; listeners change nothing. A node
 * that gives nothing (laying a block, tilling) is reported with nothing made.
 */
public final class WorkYield extends PlatformEvent {
    private final LivingEntity body;
    private final Node node;
    private final List<ItemStack> made;

    private WorkYield(LivingEntity body, Node node, List<ItemStack> made) {
        this.body = body;
        this.node = node;
        this.made = made;
    }

    public static void gave(LivingEntity body, Node node, List<ItemStack> made) {
        if (!body.level().isClientSide) {
            new WorkYield(body, node, made.stream().map(ItemStack::copy).toList()).post();
        }
    }

    public LivingEntity body() { return body; }

    public Node node() { return node; }

    public List<ItemStack> made() { return made; }
}
