package me.almana.logisticsnetworks.logic;

import me.almana.logisticsnetworks.component.RecipeCardData;
import me.almana.logisticsnetworks.data.ChannelData;
import me.almana.logisticsnetworks.data.ChannelMode;
import me.almana.logisticsnetworks.data.ChannelType;
import me.almana.logisticsnetworks.data.FlowResource;
import me.almana.logisticsnetworks.entity.LogisticsNodeEntity;
import me.almana.logisticsnetworks.filter.FilterItemData;
import me.almana.logisticsnetworks.integration.create.CreateCompat;
import me.almana.logisticsnetworks.logic.StorageContents.Held;
import me.almana.logisticsnetworks.logic.StorageContents.Reader;
import me.almana.logisticsnetworks.upgrade.NodeUpgradeData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

final class ScanLane {
    private static final int MAX_ALLOWED = 512;
    private static final int MAX_REJECTED = 16;
    static final int NEIGHBOR_READS = 2;

    final UUID network;
    final LogisticsNodeEntity node;
    final ChannelData channel;
    final int index;
    final int types;
    final int tier;
    final List<RecipeCardData> cards;

    boolean ok;
    boolean unsure;
    boolean stored;
    boolean extractable;
    boolean unbanned;
    int truncated;
    final List<Held> allowed = new ArrayList<>();
    final List<Held> rejected = new ArrayList<>();
    final long[][] stock;
    private final int looseTypes;
    private final Set<FlowResource> seen = new HashSet<>();
    private final int[] allowedCount = new int[ChannelType.values().length];
    private final int[] rejectedCount = new int[ChannelType.values().length];
    private Deque<Reader> readers;
    private int next;
    private int capable = -1;

    ScanLane(UUID network, LogisticsNodeEntity node, int index) {
        this.network = network;
        this.node = node;
        this.index = index;
        this.channel = node.getChannel(index);
        this.types = NodeUpgradeData.effectiveTypes(node, channel);
        this.tier = NodeUpgradeData.getUpgradeTier(node);
        this.cards = sends() ? RecipeSets.cards(channel.getFilterItems()) : List.of();
        this.stock = cards.stream().map(card -> new long[card.ingredients().size()]).toArray(long[][]::new);
        this.looseTypes = ChannelType.maskOf(Arrays.stream(ChannelType.values())
                .filter(type -> !hasCards() || RecipeChannel.runsLoose(channel, type)).toList());
    }

    // New nodes hold untouched receivers
    static boolean configured(ChannelData channel) {
        if (channel.isEnabled() || channel.getMode() == ChannelMode.EXPORT) return true;
        ChannelData plain = new ChannelData();
        plain.setIoSide(channel.getIoSide());
        plain.setName(channel.getName());
        plain.setTypes(channel.getTypes());
        for (ChannelType type : ChannelType.values()) {
            plain.setBatch(type, channel.getBatch(type));
        }
        return !channel.sameSettings(plain);
    }

    boolean sends() {
        return channel.getMode() == ChannelMode.EXPORT;
    }

    boolean hasCards() {
        return !cards.isEmpty();
    }

    boolean loose(ChannelType type) {
        return type.in(looseTypes);
    }

    ServerLevel level() {
        return (ServerLevel) node.level();
    }

    boolean powered() {
        return TransferEngine.isRedstoneActive(node, channel.getRedstoneMode());
    }

    boolean running() {
        return channel.isEnabled() && node.isActive() && TransferEngine.canRunChannel(node, channel)
                && CreateCompat.isResolved(node) && loaded(node, NEIGHBOR_READS) && powered();
    }

    // Border reads load neighbor chunks
    static boolean loaded(LogisticsNodeEntity node, int around) {
        if (node.isMountedOnCreate()) return true;
        BlockPos pos = node.getAttachedPos();
        var chunks = ((ServerLevel) node.level()).getChunkSource();
        return ChunkPos.rangeClosed(new ChunkPos(pos.offset(-around, 0, -around)),
                new ChunkPos(pos.offset(around, 0, around)))
                .allMatch(chunk -> chunks.getChunkNow(chunk.x, chunk.z) != null);
    }

    // Types its block can handle
    int capable(TransferCapabilityCache caps) {
        if (capable < 0) {
            if (!CreateCompat.isResolved(node) || !loaded(node, NEIGHBOR_READS)) return 0;
            capable = StorageContents.types(node, sends(), caps);
        }
        return capable;
    }

    TransferEngine.ImportTarget target() {
        return new TransferEngine.ImportTarget(node, channel, index);
    }

    // True once everything is read
    boolean read(TransferCapabilityCache caps) {
        if (readers == null) {
            readers = new ArrayDeque<>();
            boolean direct = !FilterLogic.hasConfiguredSlotMapping(channel.getFilterItems(), null);
            for (ChannelType type : ChannelType.ORDER) {
                Reader reader = type.in(types)
                        ? StorageContents.open(node, type, channel.getIoSide(), true, direct, caps) : null;
                if (reader != null) readers.add(reader);
            }
        }
        Reader reader = readers.peek();
        if (reader == null) return true;
        FilterItemData.ReadCache cache = caps.filterCache();
        int size = reader.size();
        for (int end = Math.min(size, next + StorageContents.SLICE); next < end; next++) {
            Held held = reader.at(next);
            if (held != null) add(held, cache);
        }
        if (next < size) return false;
        next = 0;
        readers.poll();
        return readers.isEmpty();
    }

    private void add(Held held, FilterItemData.ReadCache cache) {
        stored = true;
        if (!held.extractable()) return;
        extractable = true;
        if (held.banned()) return;
        unbanned = true;
        int type = held.type().ordinal();
        HolderLookup.Provider provider = node.registryAccess();
        boolean wanted = tally(held, provider);
        if (!wanted && !(loose(held.type()) && held.passes(channel.getFilterItems(), channel.getFilterMode(),
                provider, cache, held.slot()))) {
            if (rejectedCount[type]++ < MAX_REJECTED) rejected.add(held);
            return;
        }
        if (held.resource() != null && !seen.add(held.resource())) return;
        if (allowedCount[type]++ < MAX_ALLOWED) allowed.add(held);
        else truncated |= held.type().bit();
    }

    private boolean tally(Held held, HolderLookup.Provider provider) {
        boolean wanted = false;
        for (int card = 0; card < cards.size(); card++) {
            List<RecipeCardData.Ingredient> ingredients = cards.get(card).ingredients();
            for (int i = 0; i < ingredients.size(); i++) {
                if (matches(ingredients.get(i), held, provider)) {
                    stock[card][i] += held.amount();
                    wanted = true;
                }
            }
        }
        return wanted;
    }

    private static boolean matches(RecipeCardData.Ingredient ingredient, Held held, HolderLookup.Provider provider) {
        return switch (held.resource()) {
            case FlowResource.Item item -> ingredient.matches(item.stack(), provider);
            case FlowResource.Fluid fluid -> ingredient.matches(fluid.stack());
            case FlowResource.Chemical chemical -> ingredient.chemical().filter(chemical.id()::equals).isPresent();
            case null -> false;
        };
    }
}
