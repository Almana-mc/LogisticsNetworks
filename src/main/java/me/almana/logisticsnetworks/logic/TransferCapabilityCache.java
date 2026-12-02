package me.almana.logisticsnetworks.logic;

import me.almana.logisticsnetworks.integration.mekanism.ChemicalTransferHelper;
import me.almana.logisticsnetworks.integration.mekanism.DirectChemicalHandler;
import me.almana.logisticsnetworks.integration.mekanism.MekanismCompat;
import me.almana.logisticsnetworks.integration.create.CreateCompat;
import me.almana.logisticsnetworks.integration.storage.DirectStorageHandlers;
import me.almana.logisticsnetworks.integration.storage.StorageEndpoint;
import me.almana.logisticsnetworks.integration.storage.InterfaceStorageResolution;
import me.almana.logisticsnetworks.integration.storage.LinkedStorage;
import me.almana.logisticsnetworks.integration.sophisticated.SophisticatedCoreCompat;
import me.almana.logisticsnetworks.data.IoSide;
import me.almana.logisticsnetworks.entity.LogisticsNodeEntity;
import me.almana.logisticsnetworks.filter.FilterItemData;
import me.almana.logisticsnetworks.upgrade.NodeUpgradeData;
import mekanism.api.chemical.IChemicalHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public final class TransferCapabilityCache {
    private static final Direction[] DIRECTIONS = Direction.values();

    // Per-block capability lookups
    @SuppressWarnings("unchecked")
    private static final class BlockCaps {
        final BlockCapabilityCache<IItemHandler, Direction>[] items = new BlockCapabilityCache[DIRECTIONS.length + 1];
        final BlockCapabilityCache<IFluidHandler, Direction>[] fluids = new BlockCapabilityCache[DIRECTIONS.length + 1];
        final EnergySides energy = new EnergySides();
    }

    private final Map<ResourceKey<Level>, Long2ObjectOpenHashMap<BlockCaps>> blocks = new HashMap<>();
    private final FilterItemData.ReadCache filters = FilterItemData.createReadCache();
    private StorageOperation storageOperation;

    public StorageOperation storageOperation() {
        return new StorageOperation();
    }

    public FilterItemData.ReadCache filterCache() {
        return storageOperation != null ? filters : FilterItemData.createReadCache();
    }

    public final class StorageOperation implements AutoCloseable {
        private final StorageOperation previous;
        private final Map<Object, IItemHandler[]> handlers = new IdentityHashMap<>();

        private StorageOperation() {
            previous = storageOperation;
            storageOperation = this;
            filters.nextPass();
        }

        private IItemHandler itemHandler(StorageEndpoint endpoint, @Nullable IItemHandler buffer,
                boolean exporting) {
            IItemHandler[] views = handlers.computeIfAbsent(endpoint.endpointIdentity(), ignored -> new IItemHandler[2]);
            int index = exporting ? 0 : 1;
            IItemHandler existing = views[index];
            if (existing == null || DirectStorageHandlers.networkIdentity(existing) != endpoint.networkIdentity()) {
                views[index] = exporting ? DirectStorageHandlers.exportItems(endpoint, buffer)
                        : DirectStorageHandlers.importItems(endpoint);
            }
            return views[index];
        }

        @Override
        public void close() {
            storageOperation = previous;
            handlers.clear();
        }
    }

    IItemHandler findItemHandler(ServerLevel level, BlockPos pos, IoSide side) {
        Direction dir = side.direction();
        if (dir != null) return getItemHandler(level, pos, dir);
        // Mekanism null side read-only
        if (side == IoSide.NONE) return MekanismCompat.isMekanismBlock(level, pos) ? null : getItemHandler(level, pos, null);
        if (level.getBlockState(pos).getBlock() instanceof ChestBlock) {
            return getItemHandler(level, pos, Direction.UP);
        }
        BlockCaps caps = caps(level, pos);
        List<IItemHandler> found = new ArrayList<>(6);
        for (Direction face : DIRECTIONS) {
            IItemHandler handler = itemHandler(caps, level, pos, face);
            if (handler != null && !containsIdentity(found, handler)) {
                found.add(handler);
            }
        }
        if (found.isEmpty()) return null;
        return found.size() == 1 ? found.get(0) : new CombinedItemHandler(found.toArray(IItemHandler[]::new));
    }

    @Nullable
    public IItemHandler findItemHandler(LogisticsNodeEntity node, IoSide side) {
        return findItemHandler(node, side, false, false);
    }

    @Nullable
    public IItemHandler findItemExportHandler(LogisticsNodeEntity node, IoSide side,
            boolean directInterfaces) {
        return findItemHandler(node, side, directInterfaces, true);
    }

    @Nullable
    public IItemHandler findItemImportHandler(LogisticsNodeEntity node, IoSide side,
            boolean directInterfaces) {
        return findItemHandler(node, side, directInterfaces, false);
    }

    @Nullable
    private IItemHandler findItemHandler(LogisticsNodeEntity node, IoSide side,
            boolean directInterfaces, boolean exporting) {
        if (node.isMountedOnCreate()) {
            return CreateCompat.findMountedItemHandler(node);
        }
        if (side == IoSide.NONE) return findItemHandler((ServerLevel) node.level(), node.getAttachedPos(), side);
        InterfaceStorageResolution resolution = resolveInterface(node, side.direction());
        if (resolution.status() == InterfaceStorageResolution.Status.AVAILABLE) {
            if (directInterfaces) {
                IItemHandler buffer = exporting
                        ? findInterfaceBuffer((ServerLevel) node.level(), node.getAttachedPos(),
                                side.direction(), resolution.endpoint())
                        : null;
                if (storageOperation != null) {
                    return storageOperation.itemHandler(resolution.endpoint(), buffer, exporting);
                }
                return exporting
                        ? DirectStorageHandlers.exportItems(resolution.endpoint(), buffer)
                        : DirectStorageHandlers.importItems(resolution.endpoint());
            }
        }
        if (resolution.status() == InterfaceStorageResolution.Status.UNAVAILABLE) return null;
        return findItemHandler((ServerLevel) node.level(), node.getAttachedPos(), side);
    }

    static InterfaceStorageResolution resolveInterface(LogisticsNodeEntity node,
            @Nullable Direction direction) {
        if (!NodeUpgradeData.hasNetworkUpgrade(node)) return InterfaceStorageResolution.unsupported();
        return LinkedStorage.resolveInterface((ServerLevel) node.level(), node.getAttachedPos(), direction);
    }

    @Nullable
    private IItemHandler findInterfaceBuffer(ServerLevel level, BlockPos pos,
            @Nullable Direction direction, StorageEndpoint endpoint) {
        if (direction != null) return getItemHandler(level, pos, direction);
        for (Direction face : DIRECTIONS) {
            InterfaceStorageResolution resolution = LinkedStorage.resolveInterface(level, pos, face);
            if (resolution.status() == InterfaceStorageResolution.Status.AVAILABLE
                    && resolution.endpoint().endpointIdentity() == endpoint.endpointIdentity()) {
                return getItemHandler(level, pos, face);
            }
        }
        return null;
    }

    @Nullable
    IItemHandler findBulkItemHandler(ServerLevel level, BlockPos pos, IItemHandler sidedHandler) {
        if (DirectStorageHandlers.isDirect(sidedHandler)) return sidedHandler;
        if (!SophisticatedCoreCompat.isSidedWrapper(sidedHandler)) return null;
        IItemHandler unsidedHandler = getItemHandler(level, pos, null);
        return SophisticatedCoreCompat.isBulkHandler(unsidedHandler) ? unsidedHandler : null;
    }

    @Nullable
    public IItemHandler findBulkItemHandler(LogisticsNodeEntity node, IItemHandler sidedHandler) {
        if (DirectStorageHandlers.isDirect(sidedHandler)) return sidedHandler;
        if (node.isMountedOnCreate()) {
            return null;
        }
        return findBulkItemHandler((ServerLevel) node.level(), node.getAttachedPos(), sidedHandler);
    }

    IFluidHandler findFluidHandler(ServerLevel level, BlockPos pos, IoSide side) {
        Direction dir = side.direction();
        if (dir != null) return getFluidHandler(level, pos, dir);
        if (side == IoSide.NONE) return MekanismCompat.isMekanismBlock(level, pos) ? null : getFluidHandler(level, pos, null);
        List<IFluidHandler> found = new ArrayList<>(6);
        for (Direction face : DIRECTIONS) {
            IFluidHandler handler = getFluidHandler(level, pos, face);
            if (handler != null && !containsIdentity(found, handler)) {
                found.add(handler);
            }
        }
        if (found.isEmpty()) return null;
        return found.size() == 1 ? found.get(0) : new CombinedFluidHandler(found.toArray(IFluidHandler[]::new));
    }

    @Nullable
    public IFluidHandler findFluidHandler(LogisticsNodeEntity node, IoSide side) {
        return findFluidHandler(node, side, false, false);
    }

    @Nullable
    public IFluidHandler findFluidExportHandler(LogisticsNodeEntity node, IoSide side,
            boolean directInterfaces) {
        return findFluidHandler(node, side, directInterfaces, true);
    }

    @Nullable
    public IFluidHandler findFluidImportHandler(LogisticsNodeEntity node, IoSide side,
            boolean directInterfaces) {
        return findFluidHandler(node, side, directInterfaces, false);
    }

    @Nullable
    private IFluidHandler findFluidHandler(LogisticsNodeEntity node, IoSide side,
            boolean directInterfaces, boolean exporting) {
        if (node.isMountedOnCreate()) {
            return CreateCompat.findMountedFluidHandler(node);
        }
        if (side == IoSide.NONE) return findFluidHandler((ServerLevel) node.level(), node.getAttachedPos(), side);
        InterfaceStorageResolution resolution = resolveInterface(node, side.direction());
        if (resolution.status() == InterfaceStorageResolution.Status.AVAILABLE) {
            if (directInterfaces) {
                return exporting
                        ? DirectStorageHandlers.exportFluids(resolution.endpoint())
                        : DirectStorageHandlers.importFluids(resolution.endpoint());
            }
        }
        if (resolution.status() == InterfaceStorageResolution.Status.UNAVAILABLE) return null;
        return findFluidHandler((ServerLevel) node.level(), node.getAttachedPos(), side);
    }

    IEnergyStorage findEnergyHandler(ServerLevel level, BlockPos pos, IoSide side) {
        EnergySides sides = caps(level, pos).energy;
        Direction dir = side.direction();
        if (dir != null) return sides.side(level, pos, dir);
        if (side == IoSide.NONE) return MekanismCompat.isMekanismBlock(level, pos) ? null : sides.side(level, pos, null);
        return sides.all(level, pos);
    }

    IChemicalHandler findChemicalHandler(ServerLevel level, BlockPos pos, IoSide side) {
        if (side == IoSide.NONE) return ChemicalTransferHelper.getUnsidedHandler(level, pos);
        return ChemicalTransferHelper.getHandler(level, pos, side.direction());
    }

    @Nullable
    public IChemicalHandler findChemicalHandler(LogisticsNodeEntity node, IoSide side, boolean exporting) {
        ServerLevel level = (ServerLevel) node.level();
        if (side == IoSide.NONE || node.isMountedOnCreate()) return findChemicalHandler(level, node.getAttachedPos(), side);
        InterfaceStorageResolution resolution = resolveInterface(node, side.direction());
        if (resolution.status() == InterfaceStorageResolution.Status.UNAVAILABLE) return null;
        if (resolution.status() == InterfaceStorageResolution.Status.AVAILABLE && resolution.endpoint().storesChemicals())
            return DirectChemicalHandler.of(resolution.endpoint(), exporting);
        return findChemicalHandler(level, node.getAttachedPos(), side);
    }

    public void evict(ResourceKey<Level> dim, BlockPos pos) {
        Long2ObjectOpenHashMap<BlockCaps> caps = blocks.get(dim);
        if (caps != null) {
            caps.remove(pos.asLong());
        }
    }

    private BlockCaps caps(ServerLevel level, BlockPos pos) {
        return blocks.computeIfAbsent(level.dimension(), dim -> new Long2ObjectOpenHashMap<>())
                .computeIfAbsent(pos.asLong(), key -> new BlockCaps());
    }

    private static int sideIndex(@Nullable Direction dir) {
        return dir == null ? DIRECTIONS.length : dir.ordinal();
    }

    private IItemHandler getItemHandler(ServerLevel level, BlockPos pos, @Nullable Direction dir) {
        return itemHandler(caps(level, pos), level, pos, dir);
    }

    private static IItemHandler itemHandler(BlockCaps caps, ServerLevel level, BlockPos pos, @Nullable Direction dir) {
        BlockCapabilityCache<IItemHandler, Direction>[] caches = caps.items;
        int index = sideIndex(dir);
        if (caches[index] == null) {
            caches[index] = BlockCapabilityCache.create(Capabilities.ItemHandler.BLOCK, level, pos, dir);
        }
        return caches[index].getCapability();
    }

    private IFluidHandler getFluidHandler(ServerLevel level, BlockPos pos, @Nullable Direction dir) {
        BlockCapabilityCache<IFluidHandler, Direction>[] caches = caps(level, pos).fluids;
        int index = sideIndex(dir);
        if (caches[index] == null) {
            caches[index] = BlockCapabilityCache.create(Capabilities.FluidHandler.BLOCK, level, pos, dir);
        }
        return caches[index].getCapability();
    }

    private static <T> boolean containsIdentity(List<T> values, T candidate) {
        for (T value : values) {
            if (value == candidate) return true;
        }
        return false;
    }

    private static final class CombinedItemHandler implements IItemHandler {
        private final IItemHandler[] handlers;
        private final int[] slotOffsets;
        private final int totalSlots;

        CombinedItemHandler(IItemHandler[] handlers) {
            this.handlers = handlers;
            this.slotOffsets = new int[handlers.length];
            int running = 0;
            for (int i = 0; i < handlers.length; i++) {
                slotOffsets[i] = running;
                running += handlers[i].getSlots();
            }
            this.totalSlots = running;
        }

        private int handlerIndex(int slot) {
            for (int i = handlers.length - 1; i >= 0; i--) {
                if (slot >= slotOffsets[i]) return i;
            }
            return 0;
        }

        @Override
        public int getSlots() {
            return totalSlots;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            if (slot < 0 || slot >= totalSlots) return ItemStack.EMPTY;
            int index = handlerIndex(slot);
            return handlers[index].getStackInSlot(slot - slotOffsets[index]);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (slot < 0 || slot >= totalSlots) return stack;
            int index = handlerIndex(slot);
            return handlers[index].insertItem(slot - slotOffsets[index], stack, simulate);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (slot < 0 || slot >= totalSlots) return ItemStack.EMPTY;
            int index = handlerIndex(slot);
            return handlers[index].extractItem(slot - slotOffsets[index], amount, simulate);
        }

        @Override
        public int getSlotLimit(int slot) {
            if (slot < 0 || slot >= totalSlots) return 0;
            int index = handlerIndex(slot);
            return handlers[index].getSlotLimit(slot - slotOffsets[index]);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            if (slot < 0 || slot >= totalSlots) return false;
            int index = handlerIndex(slot);
            return handlers[index].isItemValid(slot - slotOffsets[index], stack);
        }
    }

    private static final class CombinedFluidHandler implements IFluidHandler {
        private final IFluidHandler[] handlers;
        private final int[] tankOffsets;
        private final int totalTanks;

        CombinedFluidHandler(IFluidHandler[] handlers) {
            this.handlers = handlers;
            this.tankOffsets = new int[handlers.length];
            int running = 0;
            for (int i = 0; i < handlers.length; i++) {
                tankOffsets[i] = running;
                running += handlers[i].getTanks();
            }
            this.totalTanks = running;
        }

        private int handlerIndex(int tank) {
            for (int i = handlers.length - 1; i >= 0; i--) {
                if (tank >= tankOffsets[i]) return i;
            }
            return 0;
        }

        @Override
        public int getTanks() {
            return totalTanks;
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            if (tank < 0 || tank >= totalTanks) return FluidStack.EMPTY;
            int index = handlerIndex(tank);
            return handlers[index].getFluidInTank(tank - tankOffsets[index]);
        }

        @Override
        public int getTankCapacity(int tank) {
            if (tank < 0 || tank >= totalTanks) return 0;
            int index = handlerIndex(tank);
            return handlers[index].getTankCapacity(tank - tankOffsets[index]);
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            if (tank < 0 || tank >= totalTanks) return false;
            int index = handlerIndex(tank);
            return handlers[index].isFluidValid(tank - tankOffsets[index], stack);
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            if (resource.isEmpty()) return 0;
            int remaining = resource.getAmount();
            int filled = 0;
            for (IFluidHandler handler : handlers) {
                if (remaining <= 0) break;
                int accepted = handler.fill(resource.copyWithAmount(remaining), action);
                if (accepted > 0) {
                    filled += accepted;
                    remaining -= accepted;
                }
            }
            return filled;
        }

        @Override
        public FluidStack drain(FluidStack resource, FluidAction action) {
            if (resource.isEmpty()) return FluidStack.EMPTY;
            int remaining = resource.getAmount();
            int totalAmount = 0;
            FluidStack template = FluidStack.EMPTY;
            for (IFluidHandler handler : handlers) {
                if (remaining <= 0) break;
                FluidStack drained = handler.drain(resource.copyWithAmount(remaining), action);
                if (drained.isEmpty()) continue;
                if (template.isEmpty()) template = drained;
                totalAmount += drained.getAmount();
                remaining -= drained.getAmount();
            }
            return template.isEmpty() ? FluidStack.EMPTY : template.copyWithAmount(totalAmount);
        }

        @Override
        public FluidStack drain(int maxDrain, FluidAction action) {
            if (maxDrain <= 0) return FluidStack.EMPTY;
            int remaining = maxDrain;
            int totalAmount = 0;
            FluidStack template = FluidStack.EMPTY;
            for (IFluidHandler handler : handlers) {
                if (remaining <= 0) break;
                FluidStack drained = template.isEmpty()
                        ? handler.drain(remaining, action)
                        : handler.drain(template.copyWithAmount(remaining), action);
                if (drained.isEmpty()) continue;
                if (template.isEmpty()) template = drained;
                totalAmount += drained.getAmount();
                remaining -= drained.getAmount();
            }
            return template.isEmpty() ? FluidStack.EMPTY : template.copyWithAmount(totalAmount);
        }
    }

    // Per-block energy caps, memoised combine
    private static final class EnergySides {
        @SuppressWarnings("unchecked")
        private final BlockCapabilityCache<IEnergyStorage, Direction>[] caches =
                new BlockCapabilityCache[DIRECTIONS.length + 1];
        private static final IEnergyStorage[] NO_HANDLERS = new IEnergyStorage[0];
        private final IEnergyStorage[] found = new IEnergyStorage[DIRECTIONS.length];
        private IEnergyStorage[] combinedOf = NO_HANDLERS;
        private IEnergyStorage combined;

        @Nullable
        IEnergyStorage side(ServerLevel level, BlockPos pos, @Nullable Direction dir) {
            int index = sideIndex(dir);
            if (caches[index] == null) {
                caches[index] = BlockCapabilityCache.create(Capabilities.EnergyStorage.BLOCK, level, pos, dir);
            }
            return caches[index].getCapability();
        }

        @Nullable
        IEnergyStorage all(ServerLevel level, BlockPos pos) {
            int count = 0;
            for (Direction face : DIRECTIONS) {
                IEnergyStorage handler = side(level, pos, face);
                if (handler != null && !seen(count, handler)) found[count++] = handler;
            }
            if (count <= 1) {
                combinedOf = NO_HANDLERS;
                combined = null;
                return count == 0 ? null : found[0];
            }
            if (!sameHandlers(count)) {
                combinedOf = Arrays.copyOf(found, count);
                combined = new CombinedEnergyHandler(combinedOf);
            }
            return combined;
        }

        private boolean sameHandlers(int count) {
            if (count != combinedOf.length) return false;
            for (int i = 0; i < count; i++) {
                if (found[i] != combinedOf[i]) return false;
            }
            return true;
        }

        private boolean seen(int count, IEnergyStorage handler) {
            for (int i = 0; i < count; i++) {
                if (found[i] == handler) return true;
            }
            return false;
        }
    }
}
