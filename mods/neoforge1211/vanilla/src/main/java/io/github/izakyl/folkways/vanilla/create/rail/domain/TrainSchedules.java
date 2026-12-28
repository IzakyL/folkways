package io.github.izakyl.folkways.vanilla.create.rail.domain;

import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleItem;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

final class TrainSchedules {
    private TrainSchedules() {
    }

    static Schedule read(ServerPlayer player, ItemStack held) {
        return ScheduleItem.getSchedule(player.registryAccess(), held);
    }

    static ItemStack take(ServerPlayer player, ScheduleRuntime runtime) {
        return runtime.returnSchedule(player.registryAccess());
    }
}
