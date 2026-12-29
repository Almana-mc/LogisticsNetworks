package me.almana.logisticsnetworks.network;

import me.almana.logisticsnetworks.LogisticsNetworks;
import me.almana.logisticsnetworks.data.NetworkProblem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

public record SyncNetworkScanPayload(int scanId, boolean start, boolean finished, String networkName, int percent,
        int loaded, int unloaded, List<NetworkProblem> problems, List<Component> notes) implements CustomPacketPayload {

    private static final StreamCodec<RegistryFriendlyByteBuf, List<NetworkProblem>> PROBLEMS =
            NetworkProblem.STREAM_CODEC.apply(ByteBufCodecs.list());
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Component>> NOTES =
            ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list());

    public static final Type<SyncNetworkScanPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(LogisticsNetworks.MOD_ID, "sync_network_scan"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SyncNetworkScanPayload> STREAM_CODEC =
            StreamCodec.of(SyncNetworkScanPayload::write, SyncNetworkScanPayload::read);

    private static void write(RegistryFriendlyByteBuf buf, SyncNetworkScanPayload payload) {
        buf.writeVarInt(payload.scanId);
        buf.writeBoolean(payload.start);
        buf.writeBoolean(payload.finished);
        buf.writeUtf(payload.networkName);
        buf.writeVarInt(payload.percent);
        buf.writeVarInt(payload.loaded);
        buf.writeVarInt(payload.unloaded);
        PROBLEMS.encode(buf, payload.problems);
        NOTES.encode(buf, payload.notes);
    }

    private static SyncNetworkScanPayload read(RegistryFriendlyByteBuf buf) {
        return new SyncNetworkScanPayload(buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readUtf(),
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), PROBLEMS.decode(buf), NOTES.decode(buf));
    }

    // Leaves the shown list alone
    public SyncNetworkScanPayload onlyNotes(List<Component> notes) {
        return new SyncNetworkScanPayload(scanId, false, true, networkName, percent, loaded, unloaded, List.of(), notes);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
