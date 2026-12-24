package me.almana.logisticsnetworks.data;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import me.almana.logisticsnetworks.component.ComponentCodecs;
import me.almana.logisticsnetworks.data.graph.GraphPosition;
import me.almana.logisticsnetworks.entity.LogisticsNodeEntity;
import me.almana.logisticsnetworks.logic.TransferEngine;
import me.almana.logisticsnetworks.upgrade.NodeUpgradeData;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public class LogisticsNetwork {

    private static final float MAX_GRAPH_COORDINATE = 1_000_000.0F;
    private static final GraphPosition INVALID_POSITION = new GraphPosition(Float.NaN, Float.NaN);

    static final Codec<LogisticsNetwork> CURRENT_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(LogisticsNetwork::getId),
            Codec.STRING.lenientOptionalFieldOf("name").forGetter(network -> Optional.of(network.name)),
            Codec.BOOL.lenientOptionalFieldOf("sleeping", true).forGetter(LogisticsNetwork::isSleeping),
            Codec.INT.lenientOptionalFieldOf("color").forGetter(network -> Optional.of(network.color)),
            Codec.LONG.lenientOptionalFieldOf("created_at", 0L).forGetter(LogisticsNetwork::getCreatedAt),
            UUIDUtil.CODEC.optionalFieldOf("owner")
                    .forGetter(network -> Optional.ofNullable(network.ownerUuid)),
            ComponentCodecs.lenientList(UUIDUtil.CODEC).lenientOptionalFieldOf("nodes", List.of())
                    .forGetter(network -> List.copyOf(network.nodeUuids)),
            Codec.STRING.orElse("").listOf().lenientOptionalFieldOf("channel_names", List.of())
                    .forGetter(network -> List.of(network.channelNames)),
            Codec.unboundedMap(Codec.STRING, graphPosition("x", "y"))
                    .lenientOptionalFieldOf("graph_positions", Map.of())
                    .forGetter(network -> network.graphPositions),
            ComponentCodecs.lenientList(labelTemplate("label", "template"))
                    .lenientOptionalFieldOf("label_templates", List.of())
                    .forGetter(LogisticsNetwork::templateEntries),
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, GlobalPos.CODEC)
                    .lenientOptionalFieldOf("node_positions", Map.of())
                    .forGetter(network -> network.lastPositions)
    ).apply(instance, LogisticsNetwork::decoded));
    static final Codec<LogisticsNetwork> LEGACY_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("Id").forGetter(LogisticsNetwork::getId),
            Codec.STRING.lenientOptionalFieldOf("Name").forGetter(network -> Optional.of(network.name)),
            Codec.BOOL.lenientOptionalFieldOf("Sleeping", true).forGetter(LogisticsNetwork::isSleeping),
            Codec.INT.lenientOptionalFieldOf("Color").forGetter(network -> Optional.of(network.color)),
            Codec.LONG.lenientOptionalFieldOf("CreatedAt", 0L).forGetter(LogisticsNetwork::getCreatedAt),
            UUIDUtil.CODEC.optionalFieldOf("OwnerUUID")
                    .forGetter(network -> Optional.ofNullable(network.ownerUuid)),
            ComponentCodecs.lenientList(UUIDUtil.CODEC.fieldOf("Node").codec())
                    .lenientOptionalFieldOf("Nodes", List.of())
                    .forGetter(network -> List.copyOf(network.nodeUuids)),
            Codec.STRING.lenientOptionalFieldOf("Name", "").codec().orElse("").listOf()
                    .lenientOptionalFieldOf("ChannelNames", List.of())
                    .forGetter(network -> List.of(network.channelNames)),
            Codec.unboundedMap(Codec.STRING, graphPosition("X", "Y"))
                    .lenientOptionalFieldOf("GraphPositions", Map.of())
                    .forGetter(network -> network.graphPositions),
            ComponentCodecs.lenientList(labelTemplate("Label", "Template"))
                    .lenientOptionalFieldOf("LabelTemplates", List.of())
                    .forGetter(LogisticsNetwork::templateEntries)
    ).apply(instance, (id, name, sleeping, color, createdAt, owner, nodes, channels, graph, templates) ->
            decoded(id, name, sleeping, color, createdAt, owner, nodes, channels, graph, templates, Map.of())));
    public static final Codec<LogisticsNetwork> CODEC = Codec.withAlternative(CURRENT_CODEC, LEGACY_CODEC);

    private final UUID id;
    private String name;
    private UUID ownerUuid;
    private int color = NetworkColors.randomColor();
    private long createdAt = System.currentTimeMillis();
    private final Set<UUID> nodeUuids = new HashSet<>();
    private final Map<String, GraphPosition> graphPositions = new HashMap<>();
    private final Map<UUID, GlobalPos> lastPositions = new HashMap<>();
    private final Map<String, LabelUpgradeTemplate> labelTemplates = new HashMap<>();
    private boolean sleeping = true;

    // Runtime flags
    private boolean dirty = false;
    private boolean scheduled = false;

    private final String[] channelNames = new String[9];

    @SuppressWarnings("unchecked")
    private final List<NodeRef>[] itemImports = new List[9];
    @SuppressWarnings("unchecked")
    private final List<NodeRef>[] fluidImports = new List[9];
    @SuppressWarnings("unchecked")
    private final List<NodeRef>[] energyImports = new List[9];
    @SuppressWarnings("unchecked")
    private final List<NodeRef>[] chemicalImports = new List[9];
    @SuppressWarnings("unchecked")
    private final List<NodeRef>[] sourceImports = new List[9];

    // Prebuilt unmodifiable views, rebuilt on cache rebuild
    private List<NodeRef>[] itemImportsView;
    private List<NodeRef>[] fluidImportsView;
    private List<NodeRef>[] energyImportsView;
    private List<NodeRef>[] chemicalImportsView;
    private List<NodeRef>[] sourceImportsView;

    // Per-node derived state, rebuilt on cache rebuild
    private List<UUID> sortedUuids = Collections.emptyList();
    private final Map<UUID, ResourceKey<Level>> nodeDimensions = new HashMap<>();
    private final Map<UUID, Boolean> dimensionalCache = new HashMap<>();
    private final Map<UUID, Integer> tierCache = new HashMap<>();

    private boolean cacheDirty = true;
    private long generation;
    private TransferEngine.PreparedNodes preparedNodes;

    public LogisticsNetwork(UUID id) {
        this(id, "Network-" + id.toString().substring(0, 6));
    }

    public LogisticsNetwork(UUID id, String name) {
        this.id = id;
        this.name = name;

        for (int i = 0; i < 9; i++) {
            this.channelNames[i] = "";
            this.itemImports[i] = new ArrayList<>();
            this.fluidImports[i] = new ArrayList<>();
            this.energyImports[i] = new ArrayList<>();
            this.chemicalImports[i] = new ArrayList<>();
            this.sourceImports[i] = new ArrayList<>();
        }
        rebuildViews();
    }

    private static LogisticsNetwork decoded(UUID id, Optional<String> name, boolean sleeping,
            Optional<Integer> color, long createdAt, Optional<UUID> owner, List<UUID> nodes,
            List<String> channelNames, Map<String, GraphPosition> graphPositions,
            List<Pair<String, LabelUpgradeTemplate>> templates, Map<UUID, GlobalPos> lastPositions) {
        LogisticsNetwork network = new LogisticsNetwork(id);
        name.ifPresent(network::setName);
        network.sleeping = sleeping;
        color.ifPresent(network::setColor);
        network.createdAt = createdAt;
        network.ownerUuid = owner.orElse(null);
        nodes.forEach(network::addNode);
        for (int i = 0; i < Math.min(channelNames.size(), 9); i++) {
            network.channelNames[i] = channelNames.get(i);
        }
        graphPositions.forEach((key, position) -> {
            if (validGraphKey(key) && validGraphPosition(position)) {
                network.graphPositions.put(key, position);
            }
        });
        templates.forEach(entry -> network.setLabelTemplate(entry.getFirst(), entry.getSecond()));
        lastPositions.forEach(network::rememberPosition);
        return network;
    }

    private static Codec<GraphPosition> graphPosition(String x, String y) {
        Codec<GraphPosition> codec = RecordCodecBuilder.create(instance -> instance.group(
                Codec.FLOAT.lenientOptionalFieldOf(x, Float.NaN).forGetter(GraphPosition::x),
                Codec.FLOAT.lenientOptionalFieldOf(y, Float.NaN).forGetter(GraphPosition::y)
        ).apply(instance, GraphPosition::new));
        return ComponentCodecs.lenient(codec, () -> INVALID_POSITION);
    }

    private static Codec<Pair<String, LabelUpgradeTemplate>> labelTemplate(String label, String template) {
        return Codec.mapPair(Codec.STRING.fieldOf(label), LabelUpgradeTemplate.CODEC.fieldOf(template)).codec();
    }

    private List<Pair<String, LabelUpgradeTemplate>> templateEntries() {
        return labelTemplates.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> Pair.of(entry.getKey(), entry.getValue()))
                .toList();
    }

    public void addNode(UUID nodeUuid) {
        if (nodeUuid != null) {
            nodeUuids.add(nodeUuid);
            markCacheDirty();
        }
    }

    public void removeNode(UUID nodeUuid) {
        nodeUuids.remove(nodeUuid);
        graphPositions.remove("node:" + nodeUuid);
        lastPositions.remove(nodeUuid);
        markCacheDirty();
    }

    public boolean rememberPosition(UUID nodeId, GlobalPos pos) {
        return nodeUuids.contains(nodeId) && !pos.equals(lastPositions.put(nodeId, pos));
    }

    @Nullable
    public GlobalPos getLastPosition(UUID nodeId) {
        return lastPositions.get(nodeId);
    }

    public Map<String, GraphPosition> getGraphPositions() {
        return Collections.unmodifiableMap(graphPositions);
    }

    public void setGraphPosition(String key, GraphPosition position) {
        if (!validGraphKey(key) || !validGraphPosition(position)) {
            throw new IllegalArgumentException("Invalid graph position");
        }
        graphPositions.put(key, position);
    }

    public void resetGraphPositions() {
        graphPositions.clear();
    }

    private static boolean validGraphKey(String key) {
        return !key.isBlank() && key.length() <= 256;
    }

    private static boolean validGraphPosition(GraphPosition position) {
        return Float.isFinite(position.x()) && Float.isFinite(position.y())
                && Math.abs(position.x()) <= MAX_GRAPH_COORDINATE
                && Math.abs(position.y()) <= MAX_GRAPH_COORDINATE;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getColor() {
        return color;
    }

    public void setColor(int color) {
        this.color = NetworkColors.mask(color);
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public boolean stampCreatedAtIfMissing() {
        if (createdAt != 0L) return false;
        createdAt = System.currentTimeMillis();
        return true;
    }

    public String getChannelName(int index) {
        if (index >= 0 && index < 9) return channelNames[index];
        return "";
    }

    public void setChannelName(int index, String name) {
        if (index >= 0 && index < 9) {
            this.channelNames[index] = name == null ? "" : name;
        }
    }

    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public void setOwnerUuid(UUID ownerUuid) {
        this.ownerUuid = ownerUuid;
    }

    public Set<UUID> getNodeUuids() {
        return Collections.unmodifiableSet(nodeUuids);
    }

    public LabelUpgradeTemplate getLabelTemplate(String label) {
        return labelTemplates.get(label);
    }

    public Set<String> getLabelNames() {
        return Collections.unmodifiableSet(labelTemplates.keySet());
    }

    public void setLabelTemplate(String label, LabelUpgradeTemplate template) {
        if (!label.isBlank()) labelTemplates.put(label, template);
    }

    public void removeLabel(String label) {
        labelTemplates.remove(label);
        graphPositions.remove("label:" + label);
    }

    public boolean isSleeping() {
        return sleeping;
    }

    public void setSleeping(boolean sleeping) {
        this.sleeping = sleeping;
    }

    public boolean isDirty() {
        return dirty;
    }

    public void setDirty(boolean dirty) {
        this.dirty = dirty;
    }

    public void markDirty() {
        this.dirty = true;
    }

    public boolean isScheduled() {
        return scheduled;
    }

    public void setScheduled(boolean scheduled) {
        this.scheduled = scheduled;
    }

    @Override
    public String toString() {
        return String.format("LogisticsNetwork{id=%s, name='%s', nodes=%d, dirty=%b, sleeping=%b}",
                id, name, nodeUuids.size(), dirty, sleeping);
    }

    public String getDebugInfo() {
        return String.format("Network %s: %d nodes [Dirty: %b, Scheduled: %b, Sleeping: %b]",
                id.toString().substring(0, 8), nodeUuids.size(), dirty, scheduled, sleeping);
    }

    public List<NodeRef>[] getItemImports() {
        return itemImportsView;
    }

    public List<NodeRef>[] getFluidImports() {
        return fluidImportsView;
    }

    public List<NodeRef>[] getEnergyImports() {
        return energyImportsView;
    }

    public List<NodeRef>[] getChemicalImports() {
        return chemicalImportsView;
    }

    public List<NodeRef>[] getSourceImports() {
        return sourceImportsView;
    }

    public List<UUID> getSortedUuids() {
        return sortedUuids;
    }

    public ResourceKey<Level> getNodeDimension(UUID nodeId) {
        return nodeDimensions.get(nodeId);
    }

    public Map<UUID, Boolean> getDimensionalCache() {
        return dimensionalCache;
    }

    public Map<UUID, Integer> getTierCache() {
        return tierCache;
    }

    @SuppressWarnings("unchecked")
    private List<NodeRef>[] copyToUnmodifiableArray(List<NodeRef>[] source) {
        List<NodeRef>[] clone = new List[9];
        for (int i = 0; i < 9; i++) {
            clone[i] = Collections.unmodifiableList(source[i]);
        }
        return clone;
    }

    public void markCacheDirty() {
        this.cacheDirty = true;
        this.generation++;
        this.preparedNodes = null;
    }

    public TransferEngine.PreparedNodes getPreparedNodes() {
        return preparedNodes;
    }

    public void setPreparedNodes(TransferEngine.PreparedNodes preparedNodes) {
        this.preparedNodes = preparedNodes;
    }

    public boolean isCacheDirty() {
        return cacheDirty;
    }

    public long getGeneration() {
        return generation;
    }

    public void clearCacheDirty() {
        this.cacheDirty = false;
    }

    private void clearAllCaches() {
        for (int i = 0; i < 9; i++) {
            this.itemImports[i] = new ArrayList<>();
            this.fluidImports[i] = new ArrayList<>();
            this.energyImports[i] = new ArrayList<>();
            this.chemicalImports[i] = new ArrayList<>();
            this.sourceImports[i] = new ArrayList<>();
        }
        nodeDimensions.clear();
        dimensionalCache.clear();
        tierCache.clear();
    }

    private void rebuildViews() {
        itemImportsView = copyToUnmodifiableArray(itemImports);
        fluidImportsView = copyToUnmodifiableArray(fluidImports);
        energyImportsView = copyToUnmodifiableArray(energyImports);
        chemicalImportsView = copyToUnmodifiableArray(chemicalImports);
        sourceImportsView = copyToUnmodifiableArray(sourceImports);
    }

    private void sortImportsByPriority() {
        for (int i = 0; i < 9; i++) {
            sortByPriority(itemImports[i]);
            sortByPriority(fluidImports[i]);
            sortByPriority(energyImports[i]);
            sortByPriority(chemicalImports[i]);
            sortByPriority(sourceImports[i]);
        }
    }

    private static void sortByPriority(List<NodeRef> refs) {
        if (refs.size() > 1) {
            refs.sort((a, b) -> Integer.compare(b.priority(), a.priority()));
        }
    }

    private static LogisticsNodeEntity findNode(MinecraftServer server, UUID nodeId) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(nodeId) instanceof LogisticsNodeEntity node) {
                return node;
            }
        }
        return null;
    }

    public void rebuildCache(NetworkRegistry registry) {
        clearAllCaches();
        sortedUuids = new ArrayList<>(nodeUuids);
        sortedUuids.sort(null);

        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            rebuildViews();
            return;
        }

        List<LogisticsNodeEntity> resolved = new ArrayList<>();

        for (UUID nodeId : sortedUuids) {
            LogisticsNodeEntity node = findNode(server, nodeId);
            if (node == null) {
                continue;
            }

            nodeDimensions.put(nodeId, node.level().dimension());
            if (rememberPosition(nodeId, GlobalPos.of(node.level().dimension(), node.getAttachedPos()))) {
                registry.setDirty();
            }
            dimensionalCache.put(nodeId, NodeUpgradeData.hasDimensionalUpgrade(node));
            tierCache.put(nodeId, NodeUpgradeData.getUpgradeTier(node));

            for (int i = 0; i < 9; i++) {
                if (channelNames[i].isEmpty()) {
                    ChannelData ch = node.getChannel(i);
                    if (ch != null && !ch.getName().isEmpty()) {
                        channelNames[i] = ch.getName();
                    }
                }
            }

            resolved.add(node);
            classifyNode(node);
        }

        sortImportsByPriority();
        rebuildViews();

        for (LogisticsNodeEntity node : resolved) {
            for (int i = 0; i < 9; i++) {
                ChannelData ch = node.getChannel(i);
                if (ch != null) {
                    ch.setName(channelNames[i]);
                }
            }
        }
    }

    private void classifyNode(LogisticsNodeEntity node) {
        for (int i = 0; i < LogisticsNodeEntity.CHANNEL_COUNT; i++) {
            if (i < 0 || i >= 9) {
                continue;
            }
            ChannelData ch = node.getChannel(i);
            if (ch == null || !ch.isEnabled()) {
                continue;
            }
            if (ch.getMode() != ChannelMode.IMPORT) {
                continue;
            }

            int types = NodeUpgradeData.effectiveTypes(node, ch);
            NodeRef ref = new NodeRef(node.getUUID(), node.getAttachedPos(), ch.getPriority());
            if (ChannelType.ITEM.in(types)) this.itemImports[i].add(ref);
            if (ChannelType.FLUID.in(types)) this.fluidImports[i].add(ref);
            if (ChannelType.ENERGY.in(types)) this.energyImports[i].add(ref);
            if (ChannelType.CHEMICAL.in(types)) this.chemicalImports[i].add(ref);
            if (ChannelType.SOURCE.in(types)) this.sourceImports[i].add(ref);
        }
    }
}
