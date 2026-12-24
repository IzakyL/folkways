package io.github.izakyl.folkways.core.card.net;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.FacilityGroups;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.facility.api.ResidentGroups;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record GroupReply(long request, GroupScope scope, boolean ok, ListTag groups, CompoundTag detail)
        implements CustomPacketPayload {
    public static final Type<GroupReply> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath("folkways_core", "group_reply"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GroupReply> STREAM_CODEC =
        StreamCodec.ofMember(GroupReply::encode, GroupReply::decode);
    private static final long MAX_BYTES = 1024 * 1024L;

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private void encode(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarLong(request);
        buffer.writeEnum(scope);
        buffer.writeBoolean(ok);
        buffer.writeNbt(groups);
        buffer.writeNbt(detail);
    }

    private static GroupReply decode(RegistryFriendlyByteBuf buffer) {
        return new GroupReply(buffer.readVarLong(), buffer.readEnum(GroupScope.class), buffer.readBoolean(),
            (ListTag) buffer.readNbt(NbtAccounter.create(MAX_BYTES)),
            (CompoundTag) buffer.readNbt(NbtAccounter.create(MAX_BYTES)));
    }

    public static ListTag groups(Colony colony) {
        return groups(colony, GroupScope.FACILITY);
    }

    public static ListTag groups(Colony colony, GroupScope scope) {
        var tree = scope == GroupScope.FACILITY ? FacilityGroups.read(colony) : ResidentGroups.read(colony);
        Operators operators = Operators.read(colony);
        ListTag list = new ListTag();
        for (var group : tree.groups().values()) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("id", group.id());
            entry.putString("name", group.name());
            group.icon().ifPresent(icon -> entry.putString("icon", icon.toString()));
            group.parent().ifPresent(parent -> entry.putUUID("parent", parent));
            entry.putInt("members", group.members().size());
            if (scope == GroupScope.FACILITY && operators.access(group.id(), true).value().shut()) {
                entry.putBoolean("shut", true);
            }
            list.add(entry);
        }
        return list;
    }
}
