package me.almana.logisticsnetworks.data;

import me.almana.logisticsnetworks.registration.Registration;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

// Null wanted means no preset
public record NetworkFix(Key key, @Nullable ChannelData seen, @Nullable ChannelData wanted, int filterSlot,
        boolean labelWorks) {

    public enum Kind {
        TYPES, SIDE, REDSTONE, CHEMICAL_UPGRADE, SOURCE_UPGRADE, DIMENSIONAL_UPGRADE, ENABLE, FILTER;

        public boolean asks() {
            return this == ENABLE || this == FILTER;
        }

        @Nullable
        public Item upgrade() {
            return switch (this) {
                case CHEMICAL_UPGRADE -> Registration.MEKANISM_CHEMICAL_UPGRADE.get();
                case SOURCE_UPGRADE -> Registration.ARS_SOURCE_UPGRADE.get();
                case DIMENSIONAL_UPGRADE -> Registration.DIMENSIONAL_UPGRADE.get();
                default -> null;
            };
        }
    }

    // Channel -1 means whole node
    public record Key(UUID node, int channel, Kind kind) {
        public static final StreamCodec<FriendlyByteBuf, Key> STREAM_CODEC = StreamCodec.of((buf, key) -> {
            buf.writeUUID(key.node);
            buf.writeVarInt(key.channel + 1);
            buf.writeEnum(key.kind);
        }, buf -> new Key(buf.readUUID(), buf.readVarInt() - 1, buf.readEnum(Kind.class)));
        // One problem needs few fixes
        public static final StreamCodec<FriendlyByteBuf, List<Key>> LIST_CODEC =
                STREAM_CODEC.apply(ByteBufCodecs.list(8));
    }
}
