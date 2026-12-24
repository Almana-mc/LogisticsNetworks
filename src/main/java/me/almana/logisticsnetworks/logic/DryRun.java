package me.almana.logisticsnetworks.logic;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import me.almana.logisticsnetworks.data.ChannelData;
import me.almana.logisticsnetworks.data.ChannelType;
import me.almana.logisticsnetworks.data.DistributionMode;
import me.almana.logisticsnetworks.data.IoSide;
import me.almana.logisticsnetworks.filter.FilterItemData;
import me.almana.logisticsnetworks.integration.mekanism.ChemicalDryRun;
import me.almana.logisticsnetworks.integration.storage.DirectItemAccess;
import me.almana.logisticsnetworks.integration.storage.DirectStorageHandlers;
import me.almana.logisticsnetworks.upgrade.NodeUpgradeData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;

// Real engine, simulate-only handlers
final class DryRun {
    private DryRun() {
    }

    static boolean moves(ScanLane from, ScanLane to, TransferCapabilityCache caps, Map<UUID, Boolean> dimensional) {
        if (from.hasCards() && RecipeChannel.dryRun(from.node, from.level(), from.channel, to.target(), from.tier, caps)) {
            return true;
        }
        for (ChannelType type : ChannelType.ORDER) {
            if (type.in(from.types & to.types) && from.loose(type) && moves(type, from, to, caps, dimensional)) {
                return true;
            }
        }
        return false;
    }

    // Types the engine refuses
    static int shared(ScanLane from, ScanLane to, int types, TransferCapabilityCache caps) {
        IoSide out = from.channel.getIoSide();
        IoSide in = to.channel.getIoSide();
        boolean sameBlock = !from.node.isMountedOnCreate() && !to.node.isMountedOnCreate()
                && TransferEngine.isSameItemStorage(from.level(), from.node.getAttachedPos(), to.level(),
                        to.node.getAttachedPos());
        if (sameBlock && from.hasCards()) return types;
        FilterItemData.ReadCache cache = caps.filterCache();
        boolean directOut = !FilterLogic.hasConfiguredSlotMapping(from.channel.getFilterItems(), cache);
        boolean directIn = !FilterLogic.hasConfiguredSlotMapping(to.channel.getFilterItems(), cache);
        int shared = 0;
        for (ChannelType type : ChannelType.listOf(types)) {
            boolean same = switch (type) {
                case ITEM -> sameBlock || same(caps.findItemExportHandler(from.node, out, directOut),
                        caps.findItemImportHandler(to.node, in, directIn));
                case FLUID -> same(caps.findFluidExportHandler(from.node, out, true),
                        caps.findFluidImportHandler(to.node, in, true));
                case CHEMICAL -> ChemicalDryRun.shared(from.node, out, to.node, in, caps);
                case SOURCE -> sameSource(from, to);
                case ENERGY -> false;
            };
            if (same) shared |= type.bit();
        }
        return shared;
    }

    private static boolean sameSource(ScanLane from, ScanLane to) {
        var source = TransferEngine.sourceEnd(from.node, from.channel.getIoSide());
        var target = TransferEngine.sourceEnd(to.node, to.channel.getIoSide());
        return source != null && target != null && source.identity() == target.identity();
    }

    private static boolean moves(ChannelType type, ScanLane from, ScanLane to, TransferCapabilityCache caps,
            Map<UUID, Boolean> dimensional) {
        int limit = NodeUpgradeData.effectiveBatch(from.channel, type, from.tier);
        return switch (type) {
            case ITEM -> movesItems(from, to, caps, dimensional);
            case FLUID -> movesFluids(from, to, limit, caps);
            case ENERGY -> movesEnergy(from, to, limit, caps);
            case CHEMICAL -> ChemicalDryRun.moves(from.node, from.channel, to.node, to.channel, limit, caps);
            case SOURCE -> movesSource(from, to, limit);
        };
    }

    private static boolean movesItems(ScanLane from, ScanLane to, TransferCapabilityCache caps,
            Map<UUID, Boolean> dimensional) {
        FilterItemData.ReadCache cache = caps.filterCache();
        ChannelData channel = from.channel;
        ItemStack[] filters = channel.getFilterItems();
        ServerLevel level = from.level();
        IItemHandler source = caps.findItemExportHandler(from.node, channel.getIoSide(),
                !FilterLogic.hasConfiguredSlotMapping(filters, cache));
        if (source == null) return false;
        List<TransferEngine.ItemTransferTarget> targets = TransferEngine.resolveItemTargets(from.node, level, channel,
                        List.of(to.target()), source, dimensional, caps, cache).targets().stream()
                .map(target -> target(target, to.channel.getIoSide())).toList();
        // One item keeps passes single
        return !targets.isEmpty() && TransferEngine.executeItemOperation(items(source), targets, 1, filters,
                channel.getFilterMode(), null, level.registryAccess(), level, from.node.getAttachedPos(), cache,
                DistributionMode.PRIORITY, null, Map.of(), List.of(), false, null, null).moved() > 0;
    }

    private static boolean movesFluids(ScanLane from, ScanLane to, int limit, TransferCapabilityCache caps) {
        FilterItemData.ReadCache cache = caps.filterCache();
        ItemStack[] filters = from.channel.getFilterItems();
        ItemStack[] importFilters = to.channel.getFilterItems();
        IoSide side = to.channel.getIoSide();
        IFluidHandler source = caps.findFluidExportHandler(from.node, from.channel.getIoSide(), true);
        IFluidHandler target = caps.findFluidImportHandler(to.node, side, true);
        if (source == null || target == null || same(source, target)) return false;
        boolean imports = FilterLogic.hasConfiguredEntrySides(importFilters, cache);
        boolean exports = FilterLogic.hasConfiguredEntrySides(filters, cache);
        EntryFaces<IFluidHandler> faces = !imports && !exports ? null
                : new EntryFaces<>(side, imports, exports, wanted -> {
                    IFluidHandler face = caps.findFluidImportHandler(to.node, wanted, true);
                    return face == null || same(source, face) ? null : fluids(face);
                });
        return TransferEngine.executeFluidOperation(fluids(source),
                List.of(new TransferEngine.FluidTransferTarget(fluids(target), importFilters,
                        to.channel.getFilterMode(), faces)), limit, filters, from.channel.getFilterMode(),
                from.level().registryAccess(), cache, false, null, false, null, null).moved() > 0;
    }

    private static boolean same(@Nullable Object source, @Nullable Object target) {
        return source != null && (source == target || DirectStorageHandlers.shareNetwork(source, target));
    }

    private static boolean movesEnergy(ScanLane from, ScanLane to, int limit, TransferCapabilityCache caps) {
        IEnergyStorage source = caps.findEnergyHandler(from.level(), from.node.getAttachedPos(),
                from.channel.getIoSide());
        IEnergyStorage target = caps.findEnergyHandler(to.level(), to.node.getAttachedPos(), to.channel.getIoSide());
        if (source == null || target == null || !source.canExtract() || !target.canReceive()) return false;
        int offered = source.extractEnergy(limit, true);
        return offered > 0 && target.receiveEnergy(offered, true) > 0;
    }

    private static boolean movesSource(ScanLane from, ScanLane to, int limit) {
        var source = TransferEngine.sourceEnd(from.node, from.channel.getIoSide());
        var target = TransferEngine.sourceEnd(to.node, to.channel.getIoSide());
        if (source == null || target == null || sameSource(from, to)) return false;
        int offered = source.extract(limit, true);
        return offered > 0 && target.receive(offered, true) > 0;
    }

    static TransferEngine.ItemTransferTarget target(TransferEngine.ItemTransferTarget target, IoSide side) {
        EntryFaces<TransferEngine.ItemTransferTarget> faces = target.faces() == null ? null
                : new EntryFaces<>(side, target.faces().imports(), target.faces().exports(), wanted -> {
                    TransferEngine.ItemTransferTarget face = target.faces().face(wanted, target);
                    return face == null ? null : target(face, side);
                });
        return new TransferEngine.ItemTransferTarget(items(target.handler()), null, target.importFilters(),
                target.importFilterMode(), target.constraints(), target.hasItemNbtFilter(), target.allowedSlots(),
                target.hasImportSlotMapping(), faces);
    }

    static TransferEngine.FluidTransferTarget target(TransferEngine.FluidTransferTarget target) {
        return new TransferEngine.FluidTransferTarget(fluids(target.handler()), target.filters(), target.mode());
    }

    static IItemHandler items(IItemHandler real) {
        return real instanceof DirectItemAccess direct ? new DirectItems(direct) : new Items(real);
    }

    static IFluidHandler fluids(IFluidHandler real) {
        return new Fluids(real);
    }

    private static class Items implements IItemHandler {
        private final IItemHandler real;

        Items(IItemHandler real) {
            this.real = real;
        }

        @Override
        public int getSlots() {
            return real.getSlots();
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return real.getStackInSlot(slot);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return real.insertItem(slot, stack, true);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return real.extractItem(slot, amount, true);
        }

        @Override
        public int getSlotLimit(int slot) {
            return real.getSlotLimit(slot);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return real.isItemValid(slot, stack);
        }
    }

    private static final class DirectItems extends Items implements DirectItemAccess {
        private final DirectItemAccess real;

        DirectItems(DirectItemAccess real) {
            super(real);
            this.real = real;
        }

        @Override
        public ItemStack insert(ItemStack stack, boolean simulate) {
            return real.insert(stack, true);
        }

        @Override
        public ItemStack extract(ItemStack stack, int amount, boolean simulate) {
            return real.extract(stack, amount, true);
        }

        @Override
        public Object2IntMap<Item> countItems() {
            return real.countItems();
        }
    }

    record Fluids(IFluidHandler real) implements IFluidHandler {
        @Override
        public int getTanks() {
            return real.getTanks();
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            return real.getFluidInTank(tank);
        }

        @Override
        public int getTankCapacity(int tank) {
            return real.getTankCapacity(tank);
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            return real.isFluidValid(tank, stack);
        }

        @Override
        public int fill(FluidStack stack, FluidAction action) {
            return real.fill(stack, FluidAction.SIMULATE);
        }

        @Override
        public FluidStack drain(FluidStack stack, FluidAction action) {
            return real.drain(stack, FluidAction.SIMULATE);
        }

        @Override
        public FluidStack drain(int amount, FluidAction action) {
            return real.drain(amount, FluidAction.SIMULATE);
        }
    }
}
