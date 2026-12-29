package me.almana.logisticsnetworks.network;

import me.almana.logisticsnetworks.LogisticsNetworks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

public record ToggleNetworkFavoritePayload(UUID networkId) implements CustomPacketPayload {

    public static final Type<ToggleNetworkFavoritePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(LogisticsNetworks.MOD_ID, "toggle_network_favorite"));

    public static final StreamCodec<FriendlyByteBuf, ToggleNetworkFavoritePayload> STREAM_CODEC = StreamCodec
            .of(ToggleNetworkFavoritePayload::write, ToggleNetworkFavoritePayload::read);

    public static ToggleNetworkFavoritePayload read(FriendlyByteBuf buf) {
        return new ToggleNetworkFavoritePayload(buf.readUUID());
    }

    public static void write(FriendlyByteBuf buf, ToggleNetworkFavoritePayload payload) {
        buf.writeUUID(payload.networkId());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
