package me.almana.logisticsnetworks.logic;

import me.almana.logisticsnetworks.component.RecipeCardData;
import me.almana.logisticsnetworks.data.ChannelData;
import me.almana.logisticsnetworks.data.ChannelType;
import me.almana.logisticsnetworks.data.DistributionMode;
import me.almana.logisticsnetworks.data.IoSide;
import me.almana.logisticsnetworks.entity.LogisticsNodeEntity;
import me.almana.logisticsnetworks.filter.FilterItemData;
import me.almana.logisticsnetworks.filter.ModFilterData;
import me.almana.logisticsnetworks.filter.NameFilterData;
import me.almana.logisticsnetworks.integration.mekanism.ChemicalDryRun;
import me.almana.logisticsnetworks.integration.mekanism.DirectChemicalHandler;
import me.almana.logisticsnetworks.integration.storage.DirectStorageHandlers;
import me.almana.logisticsnetworks.upgrade.NodeUpgradeData;
import mekanism.api.chemical.IChemicalHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

final class RecipeChannel {

    private static final ItemStack[] NO_FILTERS = new ItemStack[0];

    private RecipeChannel() {
    }

    static List<TransferEngine.ImportTarget> receivers(List<TransferEngine.ImportTarget> items,
            List<TransferEngine.ImportTarget> fluids, List<TransferEngine.ImportTarget> chemicals) {
        return Stream.of(items, fluids, chemicals).flatMap(List::stream).distinct().sorted(BridgedImports.ORDER)
                .toList();
    }

    // Cards allow whitelist entries only
    static boolean runsLoose(ChannelData channel, ChannelType type) {
        FilterItemData.ReadCache cache = FilterItemData.createReadCache();
        ItemStack[] filters = Arrays.stream(channel.getFilterItems())
                .filter(filter -> !FilterItemData.isBlacklist(filter, cache)
                        && !ModFilterData.isBlacklist(filter, cache)
                        && !NameFilterData.isBlacklist(filter, cache))
                .toArray(ItemStack[]::new);
        return switch (type) {
            case ITEM -> FilterLogic.hasConfiguredItemFilter(filters, cache);
            case FLUID -> FilterLogic.hasConfiguredFluidFilter(filters, cache);
            case CHEMICAL -> FilterLogic.hasConfiguredChemicalFilter(filters, cache);
            default -> false;
        };
    }

    static int transfer(LogisticsNodeEntity sourceNode, ServerLevel level, ChannelData channel,
            List<TransferEngine.ImportTarget> targets, int tier, Map<UUID, Boolean> dimCache,
            TransferCapabilityCache caps, boolean telemetry) {
        if (!sourceNode.isMountedOnCreate() && !level.isLoaded(sourceNode.getAttachedPos()))
            return -1;
        FilterItemData.ReadCache cache = FilterItemData.createReadCache();
        List<RecipeCardData> cards = RecipeSets.cards(channel.getFilterItems());
        Set<RecipeCardData.Kind> kinds = RecipeSets.kinds(cards);
        RecipeSets.Source source = source(sourceNode, channel, kinds, caps, cache);
        List<RecipeEndpoint> endpoints = new ArrayList<>();
        List<TransferEngine.ImportTarget> refs = new ArrayList<>();
        if (!connect(sourceNode, level, channel, targets, dimCache, source, cards, kinds, caps, cache, endpoints,
                refs))
            return -1;
        boolean robin = channel.getDistributionMode() == DistributionMode.PRIORITY_ROBIN;
        RecipeSets.Listener listener = (endpoint, resource, amount) -> {
            if (robin) {
                TransferEngine.ImportTarget ref = refs.get(endpoint);
                channel.setRecipeRobinCursor(new PriorityRobin.Cursor(ref.channel().getPriority(), ref.node().getUUID()));
            }
            if (telemetry) {
                channel.getTelemetry().recordResource(resource, amount);
                channel.getTelemetry().record(resource.type(), amount);
            }
        };
        long[] budget = budget(channel, tier);
        long[] full = budget.clone();
        int sets = RecipeSets.transfer(source, endpoints, cards, budget, channel.getDistributionMode(), listener,
                level.registryAccess(), cache);
        for (RecipeCardData.Kind kind : RecipeCardData.Kind.values()) {
            channel.setRecipeSpent(kind.channel, full[kind.ordinal()] - budget[kind.ordinal()]);
        }
        return sets;
    }

    static boolean dryRun(LogisticsNodeEntity node, ServerLevel level, ChannelData channel,
            TransferEngine.ImportTarget target, int tier, TransferCapabilityCache caps) {
        LogisticsNodeEntity receiver = target.node();
        if (!node.isMountedOnCreate() && !receiver.isMountedOnCreate()
                && TransferEngine.isSameItemStorage(level, node.getAttachedPos(), (ServerLevel) receiver.level(),
                        receiver.getAttachedPos()))
            return false;
        FilterItemData.ReadCache cache = FilterItemData.createReadCache();
        List<RecipeCardData> cards = RecipeSets.cards(channel.getFilterItems());
        Set<RecipeCardData.Kind> kinds = RecipeSets.kinds(cards);
        RecipeSets.Source source = source(node, channel, kinds, caps, cache);
        RecipeEndpoint endpoint = endpoint(target, source, cards, kinds, caps, cache);
        return !endpoint.isEmpty() && RecipeSets.transfer(dry(source), List.of(dry(endpoint)), cards,
                budget(channel, tier), DistributionMode.PRIORITY, null, level.registryAccess(), cache) > 0;
    }

    private static RecipeSets.Source dry(RecipeSets.Source source) {
        return new RecipeSets.Source(source.items() == null ? null : DryRun.items(source.items()),
                source.fluids() == null ? null : DryRun.fluids(source.fluids()),
                source.chemicals() == null ? null : ChemicalDryRun.dry(source.chemicals()));
    }

    private static RecipeEndpoint dry(RecipeEndpoint endpoint) {
        return new RecipeEndpoint(
                endpoint.items() == null ? null : DryRun.target(endpoint.items(), IoSide.ALL),
                dry(endpoint.sidedItems(), to -> DryRun.target(to, IoSide.ALL)),
                endpoint.fluids() == null ? null : DryRun.target(endpoint.fluids()),
                dry(endpoint.sidedFluids(), DryRun::target),
                endpoint.chemicals() == null ? null : dry(endpoint.chemicals()),
                dry(endpoint.sidedChemicals(), RecipeChannel::dry));
    }

    private static RecipeEndpoint.Chemicals dry(RecipeEndpoint.Chemicals to) {
        return new RecipeEndpoint.Chemicals(ChemicalDryRun.dry(to.handler()), to.filters(), to.mode());
    }

    private static <T> Map<IoSide, T> dry(Map<IoSide, T> sided, Function<T, T> wrap) {
        Map<IoSide, T> dry = new EnumMap<>(IoSide.class);
        sided.forEach((side, to) -> dry.put(side, wrap.apply(to)));
        return dry;
    }

    private static long[] budget(ChannelData channel, int tier) {
        long[] budget = new long[RecipeCardData.Kind.values().length];
        for (RecipeCardData.Kind kind : RecipeCardData.Kind.values()) {
            budget[kind.ordinal()] = NodeUpgradeData.effectiveBatch(channel, kind.channel, tier);
        }
        return budget;
    }

    // False when unreachable or paused
    private static boolean connect(LogisticsNodeEntity sourceNode, ServerLevel level, ChannelData channel,
            List<TransferEngine.ImportTarget> targets, Map<UUID, Boolean> dimCache, RecipeSets.Source source,
            List<RecipeCardData> cards, Set<RecipeCardData.Kind> kinds, TransferCapabilityCache caps,
            FilterItemData.ReadCache cache, List<RecipeEndpoint> endpoints, List<TransferEngine.ImportTarget> refs) {
        BlockPos pos = sourceNode.getAttachedPos();
        boolean sourceDim = dimCache.getOrDefault(sourceNode.getUUID(), false);
        boolean reachable = false;
        boolean usable = false;
        boolean unavailableMounted = false;
        boolean stationary = false;
        List<TransferEngine.ImportTarget> ordered = channel.getDistributionMode() == DistributionMode.PRIORITY_ROBIN
                ? PriorityRobin.rotate(targets, channel.getRecipeRobinCursor(), t -> t.channel().getPriority(),
                        t -> t.node().getUUID())
                : TransferEngine.orderTargets(targets, channel, sourceNode, ChannelType.ITEM);
        for (TransferEngine.ImportTarget target : ordered) {
            LogisticsNodeEntity node = target.node();
            if (node == sourceNode || !node.isValidNode()
                    || !TransferEngine.canReach(sourceNode, node, sourceDim, dimCache))
                continue;
            reachable = true;
            stationary |= !node.isMountedOnCreate();
            ServerLevel targetLevel = (ServerLevel) node.level();
            if (!node.isMountedOnCreate() && !targetLevel.isLoaded(node.getAttachedPos()))
                continue;
            if (!sourceNode.isMountedOnCreate() && !node.isMountedOnCreate()
                    && TransferEngine.isSameItemStorage(level, pos, targetLevel, node.getAttachedPos()))
                continue;
            RecipeEndpoint endpoint = endpoint(target, source, cards, kinds, caps, cache);
            if (endpoint.isEmpty()) {
                unavailableMounted |= node.isMountedOnCreate();
                continue;
            }
            usable = true;
            endpoints.add(endpoint);
            refs.add(target);
        }
        return reachable
                && !TransferEngine.shouldPauseForUnavailableMountedTargets(usable, unavailableMounted, stationary);
    }

    private static RecipeSets.Source source(LogisticsNodeEntity node, ChannelData channel,
            Set<RecipeCardData.Kind> kinds, TransferCapabilityCache caps, FilterItemData.ReadCache cache) {
        IoSide side = channel.getIoSide();
        boolean direct = !FilterLogic.hasConfiguredSlotMapping(channel.getFilterItems(), cache);
        int types = NodeUpgradeData.effectiveTypes(node, channel);
        boolean chemicals = kinds.contains(RecipeCardData.Kind.CHEMICAL) && ChannelType.CHEMICAL.in(types);
        return new RecipeSets.Source(
                kinds.contains(RecipeCardData.Kind.ITEM) && ChannelType.ITEM.in(types)
                        ? caps.findItemExportHandler(node, side, direct) : null,
                kinds.contains(RecipeCardData.Kind.FLUID) && ChannelType.FLUID.in(types)
                        ? caps.findFluidExportHandler(node, side, true) : null,
                chemicals ? caps.findChemicalHandler(node, side, true) : null);
    }

    private static RecipeEndpoint endpoint(TransferEngine.ImportTarget target, RecipeSets.Source source,
            List<RecipeCardData> cards, Set<RecipeCardData.Kind> kinds, TransferCapabilityCache caps,
            FilterItemData.ReadCache cache) {
        int accepts = NodeUpgradeData.effectiveTypes(target.node(), target.channel());
        IoSide own = target.channel().getIoSide();
        boolean items = source.items() != null && kinds.contains(RecipeCardData.Kind.ITEM)
                && ChannelType.ITEM.in(accepts);
        boolean fluids = source.fluids() != null && kinds.contains(RecipeCardData.Kind.FLUID)
                && ChannelType.FLUID.in(accepts);
        boolean chemicals = source.chemicals() != null && ChannelType.CHEMICAL.in(accepts);
        return new RecipeEndpoint(
                items ? items(target, own, source.items(), caps, cache) : null,
                items ? sided(cards, RecipeCardData.Kind.ITEM, side -> items(target, side, source.items(), caps, cache))
                        : Map.of(),
                fluids ? fluids(target, own, source.fluids(), caps) : null,
                fluids ? sided(cards, RecipeCardData.Kind.FLUID, side -> fluids(target, side, source.fluids(), caps))
                        : Map.of(),
                chemicals ? chemicals(target, own, source.chemicals(), caps) : null,
                chemicals ? sided(cards, RecipeCardData.Kind.CHEMICAL,
                        side -> chemicals(target, side, source.chemicals(), caps)) : Map.of());
    }

    private static <T> Map<IoSide, T> sided(List<RecipeCardData> cards, RecipeCardData.Kind kind,
            Function<IoSide, T> resolve) {
        Map<IoSide, T> sided = new EnumMap<>(IoSide.class);
        for (IoSide side : RecipeSets.sides(cards, kind)) {
            T to = resolve.apply(side);
            if (to != null) sided.put(side, to);
        }
        return sided;
    }

    @Nullable
    private static TransferEngine.ItemTransferTarget items(TransferEngine.ImportTarget target, IoSide side,
            @Nullable IItemHandler from, TransferCapabilityCache caps, FilterItemData.ReadCache cache) {
        ItemStack[] filters = target.channel().getFilterItems();
        boolean mapped = FilterLogic.hasConfiguredSlotMapping(filters, cache);
        IItemHandler handler = caps.findItemImportHandler(target.node(), side, !mapped);
        if (handler == null || handler == from || from != null && DirectStorageHandlers.shareNetwork(from, handler))
            return null;
        return new TransferEngine.ItemTransferTarget(handler,
                mapped ? null : caps.findBulkItemHandler(target.node(), handler), filters,
                target.channel().getFilterMode(), TransferAmountRules.collect(NO_FILTERS, filters, cache),
                FilterLogic.hasConfiguredItemNbtFilter(filters, cache), null, mapped);
    }

    @Nullable
    private static TransferEngine.FluidTransferTarget fluids(TransferEngine.ImportTarget target, IoSide side,
            @Nullable IFluidHandler from, TransferCapabilityCache caps) {
        IFluidHandler handler = caps.findFluidImportHandler(target.node(), side, true);
        if (handler == null || handler == from || from != null && DirectStorageHandlers.shareNetwork(from, handler))
            return null;
        return new TransferEngine.FluidTransferTarget(handler, target.channel().getFilterItems(),
                target.channel().getFilterMode());
    }

    @Nullable
    private static RecipeEndpoint.Chemicals chemicals(TransferEngine.ImportTarget target, IoSide side,
            IChemicalHandler from, TransferCapabilityCache caps) {
        LogisticsNodeEntity node = target.node();
        if (node.isMountedOnCreate())
            return null;
        IChemicalHandler handler = caps.findChemicalHandler(node, side, false);
        if (handler == null || handler == from || DirectChemicalHandler.shareNetwork(from, handler))
            return null;
        return new RecipeEndpoint.Chemicals(handler, target.channel().getFilterItems(),
                target.channel().getFilterMode());
    }
}
