package me.almana.logisticsnetworks.network;

import me.almana.logisticsnetworks.LogisticsNetworks;
import me.almana.logisticsnetworks.data.NetworkRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record NetworkScanActionPayload(boolean rescan) implements CustomPacketPayload {
    public static final Type<NetworkScanActionPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(LogisticsNetworks.MOD_ID, "network_scan_action"));
    public static final StreamCodec<FriendlyByteBuf, NetworkScanActionPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> buf.writeBoolean(payload.rescan),
            buf -> new NetworkScanActionPayload(buf.readBoolean()));

    public static void handle(NetworkScanActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            NetworkRegistry registry = NetworkRegistry.get(player.serverLevel());
            if (payload.rescan) registry.getScans().rescan(player, registry);
            else registry.getScans().cancel(player.getUUID());
        });
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
