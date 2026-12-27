package me.almana.logisticsnetworks.network;

import me.almana.logisticsnetworks.LogisticsNetworks;
import me.almana.logisticsnetworks.data.NetworkFix;
import me.almana.logisticsnetworks.data.NetworkRegistry;
import me.almana.logisticsnetworks.logic.NetworkScans;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

public record NetworkScanActionPayload(Action action, List<NetworkFix.Key> fixes) implements CustomPacketPayload {
    public enum Action { CLOSE, RESCAN, FIX, EDIT }

    public static final Type<NetworkScanActionPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(LogisticsNetworks.MOD_ID, "network_scan_action"));
    public static final StreamCodec<FriendlyByteBuf, NetworkScanActionPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeEnum(payload.action);
                NetworkFix.Key.LIST_CODEC.encode(buf, payload.fixes);
            },
            buf -> new NetworkScanActionPayload(buf.readEnum(Action.class),
                    NetworkFix.Key.LIST_CODEC.decode(buf)));

    public NetworkScanActionPayload(Action action) {
        this(action, List.of());
    }

    public static void handle(NetworkScanActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            NetworkRegistry registry = NetworkRegistry.get(player.serverLevel());
            NetworkScans scans = registry.getScans();
            switch (payload.action) {
                case CLOSE -> scans.cancel(player.getUUID());
                case RESCAN -> scans.rescan(player, registry);
                case FIX -> scans.fix(player, registry, payload.fixes);
                case EDIT -> scans.edit(player, registry, payload.fixes);
            }
        });
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
