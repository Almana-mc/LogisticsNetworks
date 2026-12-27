package me.almana.logisticsnetworks.logic;

import me.almana.logisticsnetworks.data.LogisticsNetwork;
import me.almana.logisticsnetworks.data.NetworkFix;
import me.almana.logisticsnetworks.data.NetworkRegistry;
import me.almana.logisticsnetworks.network.SyncNetworkScanPayload;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class NetworkScans {
    private static final long BUDGET_NANOS = 2_000_000L;
    private static final int SEND_INTERVAL = 4;

    private static final class Session {
        private final UUID networkId;
        // Null once fully sent
        @Nullable
        private NetworkScan scan;
        private Map<NetworkFix.Key, NetworkFix> fixes = Map.of();
        private SyncNetworkScanPayload last;
        private boolean editing;

        Session(UUID networkId) {
            this.networkId = networkId;
        }
    }

    private final Map<UUID, Session> sessions = new HashMap<>();
    private int nextId;

    public void start(ServerPlayer player, UUID networkId, NetworkRegistry registry) {
        Session session = new Session(networkId);
        if (network(player, session, registry) == null) return;
        sessions.put(player.getUUID(), session);
        scan(player, session, registry, List.of());
    }

    public void rescan(ServerPlayer player, NetworkRegistry registry) {
        Session session = idle(player);
        if (session != null) scan(player, session, registry, List.of());
    }

    public void fix(ServerPlayer player, NetworkRegistry registry, List<NetworkFix.Key> keys) {
        Session session = idle(player);
        LogisticsNetwork network = session == null ? null : network(player, session, registry);
        if (network == null) return;
        NetworkRepair repair = new NetworkRepair(player, network);
        keys.stream().distinct().map(session.fixes::get).filter(Objects::nonNull).forEach(repair::apply);
        finish(player, session, registry, repair);
    }

    public void edit(ServerPlayer player, NetworkRegistry registry, List<NetworkFix.Key> keys) {
        Session session = idle(player);
        LogisticsNetwork network = session == null ? null : network(player, session, registry);
        NetworkFix fix = keys.isEmpty() || network == null ? null : session.fixes.get(keys.getFirst());
        if (fix == null) return;
        NetworkRepair repair = new NetworkRepair(player, network);
        session.editing = repair.openFilter(fix);
        if (!session.editing) finish(player, session, registry, repair);
    }

    private void finish(ServerPlayer player, Session session, NetworkRegistry registry, NetworkRepair repair) {
        repair.notes().forEach(player::sendSystemMessage);
        if (repair.stale()) scan(player, session, registry, repair.notes());
        else PacketDistributor.sendToPlayer(player, session.last.onlyNotes(repair.notes()));
    }

    // Filter opened from this screen
    public boolean isEditing(ServerPlayer player) {
        Session session = sessions.get(player.getUUID());
        return session != null && session.editing;
    }

    public void cancel(UUID playerId) {
        sessions.remove(playerId);
    }

    @Nullable
    private Session idle(ServerPlayer player) {
        Session session = sessions.get(player.getUUID());
        return session == null || session.scan != null || session.editing ? null : session;
    }

    @Nullable
    private static LogisticsNetwork network(ServerPlayer player, Session session, NetworkRegistry registry) {
        LogisticsNetwork network = registry.getNetwork(session.networkId);
        if (network == null) return null;
        if (NodeAccessPolicy.canAccess(network.getOwnerUuid(), player)) return network;
        player.displayClientMessage(Component.translatable("message.logisticsnetworks.not_owner"), true);
        return null;
    }

    private void scan(ServerPlayer player, Session session, NetworkRegistry registry, List<Component> notes) {
        LogisticsNetwork network = network(player, session, registry);
        if (network == null) return;
        session.scan = new NetworkScan(nextId++, network, registry, player.getServer(),
                peer -> NodeAccessPolicy.canAccess(peer.getOwnerUuid(), player));
        send(player, session, notes);
    }

    private static void send(ServerPlayer player, Session session, List<Component> notes) {
        session.last = session.scan.drain(notes);
        PacketDistributor.sendToPlayer(player, session.last);
        if (session.last.finished()) {
            session.fixes = session.scan.fixes();
            session.scan = null;
        }
    }

    public void tick(NetworkRegistry registry, MinecraftServer server) {
        if (sessions.isEmpty()) return;
        try (var operation = registry.getCapabilityCache().storageOperation()) {
            work(System.nanoTime() + BUDGET_NANOS);
        }
        boolean send = server.getTickCount() % SEND_INTERVAL == 0;
        for (UUID playerId : List.copyOf(sessions.keySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            Session session = sessions.get(playerId);
            if (player == null) {
                sessions.remove(playerId);
            } else if (session.editing && player.containerMenu == player.inventoryMenu) {
                session.editing = false;
                scan(player, session, registry, List.of());
            } else if (send && session.scan != null) {
                send(player, session, List.of());
            }
        }
    }

    private void work(long deadline) {
        List<NetworkScan> scans = new ArrayList<>();
        for (Session session : sessions.values()) {
            if (session.scan != null) scans.add(session.scan);
        }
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
