package me.almana.logisticsnetworks.logic;

import me.almana.logisticsnetworks.data.LogisticsNetwork;
import me.almana.logisticsnetworks.data.NetworkRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class NetworkScans {
    private static final long BUDGET_NANOS = 2_000_000L;
    private static final int SEND_INTERVAL = 4;

    private final Map<UUID, NetworkScan> running = new HashMap<>();
    // Finished scans allow rescanning
    private final Map<UUID, UUID> lastNetwork = new HashMap<>();
    private int nextId;

    public void start(ServerPlayer player, UUID networkId, NetworkRegistry registry) {
        LogisticsNetwork network = registry.getNetwork(networkId);
        if (network == null) return;
        if (!NodeAccessPolicy.canAccess(network.getOwnerUuid(), player)) {
            player.displayClientMessage(Component.translatable("message.logisticsnetworks.not_owner"), true);
            return;
        }
        NetworkScan scan = new NetworkScan(nextId++, network, registry, player.getServer(),
                peer -> NodeAccessPolicy.canAccess(peer.getOwnerUuid(), player));
        running.put(player.getUUID(), scan);
        lastNetwork.put(player.getUUID(), networkId);
        PacketDistributor.sendToPlayer(player, scan.drain());
    }

    public void rescan(ServerPlayer player, NetworkRegistry registry) {
        UUID networkId = lastNetwork.get(player.getUUID());
        if (networkId != null && !running.containsKey(player.getUUID())) start(player, networkId, registry);
    }

    public void cancel(UUID playerId) {
        running.remove(playerId);
        lastNetwork.remove(playerId);
    }

    public void tick(NetworkRegistry registry, MinecraftServer server) {
        if (running.isEmpty()) return;
        try (var operation = registry.getCapabilityCache().storageOperation()) {
            work(System.nanoTime() + BUDGET_NANOS);
        }
        boolean send = server.getTickCount() % SEND_INTERVAL == 0;
        running.entrySet().removeIf(entry -> {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) return true;
            if (!send) return false;
            var payload = entry.getValue().drain();
            PacketDistributor.sendToPlayer(player, payload);
            return payload.finished();
        });
    }

    private void work(long deadline) {
        List<NetworkScan> scans = new ArrayList<>(running.values());
        while (true) {
            scans.removeIf(NetworkScan::finished);
            if (scans.isEmpty()) return;
            for (NetworkScan scan : scans) {
                scan.advance();
                if (System.nanoTime() >= deadline) return;
            }
        }
    }
}
