package io.github.izakyl.folkways.core.card.net;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.NativeFields;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.FacilityGroups;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.facility.api.ResidentGroups;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

public record GroupReply(long request, GroupScope scope, boolean ok, ListTag groups, CompoundTag detail)
        implements PlayPayload {
    public static final Type<GroupReply> TYPE =
        new Type<>(PlatformIds.of("folkways_core", "group_reply"));
    public static final PacketCodec<FriendlyByteBuf, GroupReply> STREAM_CODEC =
        PacketCodec.ofMember(GroupReply::encode, GroupReply::decode);
    private static final long MAX_BYTES = 1024 * 1024L;

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }

    private void encode(FriendlyByteBuf buffer) {
        buffer.writeVarLong(request);
        buffer.writeEnum(scope);
        buffer.writeBoolean(ok);
        CompoundTag listed = new CompoundTag();
        listed.put("groups", groups);
        buffer.writeNbt(listed);
        buffer.writeNbt(detail);
    }

    private static GroupReply decode(FriendlyByteBuf buffer) {
        return new GroupReply(buffer.readVarLong(), buffer.readEnum(GroupScope.class), buffer.readBoolean(),
            NativeFields.readTag(buffer, MAX_BYTES).getList("groups", Tag.TAG_COMPOUND),
            NativeFields.readTag(buffer, MAX_BYTES));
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
