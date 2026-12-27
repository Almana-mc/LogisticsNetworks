package me.almana.logisticsnetworks.logic;

import com.mojang.logging.LogUtils;
import me.almana.logisticsnetworks.data.ChannelType;
import me.almana.logisticsnetworks.data.LogisticsNetwork;
import me.almana.logisticsnetworks.data.ChannelData;
import me.almana.logisticsnetworks.data.NetworkFix;
import me.almana.logisticsnetworks.data.NetworkProblem;
import me.almana.logisticsnetworks.data.NetworkProblem.Tab;
import me.almana.logisticsnetworks.data.NetworkRegistry;
import me.almana.logisticsnetworks.data.ServerRackLinks;
import me.almana.logisticsnetworks.entity.LogisticsNodeEntity;
import me.almana.logisticsnetworks.integration.create.CreateCompat;
import me.almana.logisticsnetworks.network.SyncNetworkScanPayload;
import me.almana.logisticsnetworks.upgrade.NodeUpgradeData;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

// Steps return true when done
public final class NetworkScan {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_PER_PACKET = 64;
    private static final int GATHER_PERCENT = 30;
    private static final int MAX_SKIPS = 64;

    private record Key(UUID network, int channel) {
    }

    private record Step(@Nullable ScanLane lane, BooleanSupplier run) {
    }

    private final class Pairing implements BooleanSupplier {
        private final ScanLane sender;
        private Iterator<ScanLane> receivers;

        Pairing(ScanLane sender) {
            this.sender = sender;
        }

        @Override
        public boolean getAsBoolean() {
            if (!sender.running()) {
                sender.unsure = true;
                return true;
            }
            if (!sender.read(caps)) return false;
            if (sender.allowed.isEmpty()) return true;
            if (receivers == null) receivers = partners(sender).iterator();
            for (int skipped = 0; skipped < MAX_SKIPS && receivers.hasNext(); skipped++) {
                if (test(receivers.next())) return false;
            }
            return !receivers.hasNext();
        }

        // False when nothing was simulated
        private boolean test(ScanLane receiver) {
            if (sender.ok && receiver.ok || (sender.types & receiver.types) == 0 || !reaches(sender, receiver)) {
                return false;
            }
            if (!receiver.running()) {
                receiver.unsure = true;
                return false;
            }
            if (DryRun.moves(sender, receiver, caps, dimensional)) {
                sender.ok = true;
                receiver.ok = true;
            }
            return true;
        }
    }

    final TransferCapabilityCache caps;
    final Map<UUID, Boolean> dimensional = new HashMap<>();
    final UUID networkId;
    private final int id;
    private final LogisticsNetwork network;
    private final MinecraftServer server;
    private final List<ServerRackLinks.Link> links;
    private final Deque<Step> steps = new ArrayDeque<>();
    private final Map<Key, List<ScanLane>> lanes = new HashMap<>();
    private final Set<UUID> hidden = new HashSet<>();
    private final Set<UUID> partlyLoaded = new HashSet<>();
    private final List<ScanLane> ordered = new ArrayList<>();
    private final Deque<NetworkProblem> unsent = new ArrayDeque<>();
    private final Map<NetworkFix.Key, NetworkFix> fixes = new LinkedHashMap<>();
    private final int gatherSteps;
    private int checkSteps;
    private boolean started;
    private int loaded;
    private int unloaded;

    NetworkScan(int id, LogisticsNetwork network, NetworkRegistry registry, MinecraftServer server,
            Predicate<LogisticsNetwork> access) {
        this.id = id;
        this.network = network;
        this.networkId = network.getId();
        this.server = server;
        this.caps = registry.getCapabilityCache();
        this.links = registry.getRackLinks().linksFor(networkId);
        for (UUID node : List.copyOf(network.getNodeUuids())) {
            steps.add(new Step(null, () -> gather(node)));
        }
        links.stream().map(ServerRackLinks.Link::peer).distinct().map(registry::getNetwork)
                .filter(peer -> peer != null).forEach(peer -> {
                    if (!access.test(peer)) hidden.add(peer.getId());
                    for (UUID node : List.copyOf(peer.getNodeUuids())) {
                        steps.add(new Step(null, () -> gatherPeer(peer.getId(), node)));
                    }
                });
        steps.add(new Step(null, this::queueChecks));
        gatherSteps = steps.size();
    }

    boolean finished() {
        return steps.isEmpty();
    }

    void advance() {
        Step step = steps.peek();
        boolean done;
        try {
            done = step.run.getAsBoolean();
        } catch (RuntimeException e) {
            LOGGER.warn("Debug scan step failed in network {}", networkId, e);
            // Second failure drops the step
            done = step.lane == null || step.lane.unsure;
            if (step.lane != null) step.lane.unsure = true;
        }
        if (done) steps.poll();
    }

    private boolean gather(UUID nodeId) {
        LogisticsNodeEntity node = TransferEngine.findNode(server, nodeId, null);
        if (node == null || !node.isActive()) {
            unloaded++;
            partlyLoaded.add(networkId);
            reportMissing(nodeId);
            return true;
        }
        loaded++;
        dimensional.put(nodeId, NodeUpgradeData.hasDimensionalUpgrade(node));
        boolean enabled = false;
        for (int i = 0; i < LogisticsNodeEntity.CHANNEL_COUNT; i++) {
            enabled |= node.getChannel(i).isEnabled();
            if (ScanLane.configured(node.getChannel(i))) add(new ScanLane(networkId, node, i));
        }
        if (!enabled) report(Tab.PROBLEM, node, -1, text("no_channel"), List.of(), null);
        return true;
    }

    private boolean gatherPeer(UUID peer, UUID nodeId) {
        LogisticsNodeEntity node = TransferEngine.findNode(server, nodeId, null);
        if (node == null || !node.isActive()) {
            partlyLoaded.add(peer);
            return true;
        }
        dimensional.put(nodeId, NodeUpgradeData.hasDimensionalUpgrade(node));
        links.stream().filter(link -> link.peer().equals(peer)).mapToInt(ServerRackLinks.Link::peerChannel).distinct()
                .filter(channel -> ScanLane.configured(node.getChannel(channel)))
                .forEach(channel -> add(new ScanLane(peer, node, channel)));
        return true;
    }

    private void add(ScanLane lane) {
        lanes.computeIfAbsent(new Key(lane.network, lane.index), key -> new ArrayList<>()).add(lane);
        ordered.add(lane);
    }

    private boolean queueChecks() {
        for (ScanLane lane : ordered) {
            if (lane.channel.isEnabled() && lane.sends()) {
                steps.add(new Step(lane, new Pairing(lane)));
            }
        }
        for (ScanLane lane : ordered) {
            if (lane.channel.isEnabled() && lane.network.equals(networkId)) {
                steps.add(new Step(lane, new LaneReport(this, lane)));
            }
        }
        checkSteps = steps.size() - 1;
        return true;
    }

    private List<Key> partnerKeys(ScanLane lane) {
        List<Key> keys = new ArrayList<>();
        boolean home = lane.network.equals(networkId);
        if (home) keys.add(new Key(networkId, lane.index));
        for (ServerRackLinks.Link link : links) {
            if (home && link.channel() == lane.index) keys.add(new Key(link.peer(), link.peerChannel()));
            if (!home && link.peer().equals(lane.network) && link.peerChannel() == lane.index) {
                keys.add(new Key(networkId, link.channel()));
            }
        }
        return keys.stream().distinct().toList();
    }

    // Opposite mode, rack links included
    List<ScanLane> partners(ScanLane lane) {
        return partnerKeys(lane).stream().flatMap(key -> lanes.getOrDefault(key, List.of()).stream())
                .filter(other -> other.sends() != lane.sends() && other.node != lane.node).toList();
    }

    boolean missesPartners(ScanLane lane) {
        return partnerKeys(lane).stream().anyMatch(key -> partlyLoaded.contains(key.network));
    }

    // Player cannot see that network
    boolean hidden(ScanLane lane) {
        return hidden.contains(lane.network);
    }

    boolean reaches(ScanLane from, ScanLane to) {
        return TransferEngine.canReach(from.node, to.node, dimensional.getOrDefault(from.node.getUUID(), false),
                dimensional);
    }

    private void reportMissing(UUID nodeId) {
        GlobalPos pos = network.getLastPosition(nodeId);
        String key = "unloaded.unknown";
        if (pos != null) {
            ServerLevel level = server.getLevel(pos.dimension());
            boolean present = level != null && level.isLoaded(pos.pos())
                    && level.areEntitiesLoaded(ChunkPos.asLong(pos.pos()));
            key = present ? "unloaded.gone" : "unloaded.chunk";
        }
        unsent.add(new NetworkProblem(Tab.UNLOADED, nodeId, Optional.ofNullable(pos), text("unloaded.node"), "", -1,
                text(key), List.of(), Optional.empty()));
    }

    Map<NetworkFix.Key, NetworkFix> fixes() {
        return fixes;
    }

    // Same label shares all settings
    private List<ScanLane> labelGroup(ScanLane lane) {
        String label = lane.node.getNodeLabel();
        if (label.isEmpty()) return List.of(lane);
        return lanes.getOrDefault(new Key(lane.network, lane.index), List.of()).stream()
                .filter(other -> label.equals(other.node.getNodeLabel())).toList();
    }

    // Linked networks stay untouched
    @Nullable
    NetworkFix.Key addFix(ScanLane lane, NetworkFix.Kind kind, int filterSlot, @Nullable Consumer<ChannelData> change) {
        if (!lane.network.equals(networkId)) return null;
        ChannelData seen = copy(lane.channel);
        ChannelData wanted = change == null ? null : copy(seen);
        if (change != null) {
            change.accept(wanted);
            if (wanted.sameSettings(seen)) return null;
        }
        boolean labelWorks = !kind.asks() && labelGroup(lane).stream().anyMatch(other -> other != lane && other.ok);
        NetworkFix.Key key = new NetworkFix.Key(lane.node.getUUID(), lane.index, kind);
        fixes.putIfAbsent(key, new NetworkFix(key, seen, wanted, filterSlot, labelWorks));
        return key;
    }

    @Nullable
    NetworkFix.Key addUpgrade(ScanLane lane, NetworkFix.Kind kind) {
        if (!lane.network.equals(networkId)) return null;
        NetworkFix.Key key = new NetworkFix.Key(lane.node.getUUID(), -1, kind);
        fixes.putIfAbsent(key, new NetworkFix(key, null, null, -1, false));
        return key;
    }

    NetworkProblem.Question question(ScanLane lane, @Nullable Component change) {
        return new NetworkProblem.Question(Optional.ofNullable(change),
                labelGroup(lane).size() > 1 ? lane.node.getNodeLabel() : "");
    }

    private static ChannelData copy(ChannelData channel) {
        ChannelData copy = new ChannelData();
        copy.copyFrom(channel);
        return copy;
    }

    void report(Tab tab, ScanLane lane, Component text, List<NetworkFix.Key> fixes,
            @Nullable NetworkProblem.Question question) {
        report(tab, lane.node, lane.index, text, fixes, question);
    }

    private void report(Tab tab, LogisticsNodeEntity node, int channel, Component text,
            List<NetworkFix.Key> fixes, @Nullable NetworkProblem.Question question) {
        unsent.add(new NetworkProblem(tab, node.getUUID(),
                Optional.of(GlobalPos.of(node.level().dimension(), node.getAttachedPos())),
                ScanLane.loaded(node, 0) ? CreateCompat.getAttachedBlockState(node).getBlock().getName()
                        : text("unloaded.node"), node.getNodeLabel(), channel, text, List.copyOf(fixes),
                Optional.ofNullable(question)));
    }

    static Component text(String key, Object... args) {
        return Component.translatable("gui.logisticsnetworks.debug." + key, args);
    }

    static Component types(int mask) {
        return FilterReason.join(ChannelType.listOf(mask).stream().map(StorageContents::typeName).toList());
    }

    SyncNetworkScanPayload drain(List<Component> notes) {
        List<NetworkProblem> batch = new ArrayList<>();
        while (batch.size() < MAX_PER_PACKET && !unsent.isEmpty()) {
            batch.add(unsent.poll());
        }
        boolean start = !started;
        started = true;
        return new SyncNetworkScanPayload(id, start, finished() && unsent.isEmpty(), network.getName(), percent(),
                loaded, unloaded, batch, notes);
    }

    private int percent() {
        if (finished()) return 100;
        if (checkSteps == 0) return GATHER_PERCENT * (gatherSteps - steps.size()) / gatherSteps;
        return GATHER_PERCENT + (100 - GATHER_PERCENT) * (checkSteps - steps.size()) / checkSteps;
    }
}
