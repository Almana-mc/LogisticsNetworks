package me.almana.logisticsnetworks.logic;

import me.almana.logisticsnetworks.data.ChannelType;
import me.almana.logisticsnetworks.data.FilterMode;
import me.almana.logisticsnetworks.data.FlowResource;
import me.almana.logisticsnetworks.data.IoSide;
import me.almana.logisticsnetworks.entity.LogisticsNodeEntity;
import me.almana.logisticsnetworks.filter.FilterItemData;
import me.almana.logisticsnetworks.integration.ars.ArsCompat;
import me.almana.logisticsnetworks.integration.mekanism.ChemicalContents;
import me.almana.logisticsnetworks.integration.mekanism.MekanismCompat;
import me.almana.logisticsnetworks.registration.ModTags;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.stream.IntStream;

public final class StorageContents {
    static final int SLICE = 256;
    private static final int PROBE = 1000;

    public record Held(ChannelType type, @Nullable FlowResource resource, int slot, long amount, boolean extractable,
            boolean banned) {
        Held upTo(int limit) {
            return new Held(type, resource, slot, Math.min(amount, limit), extractable, banned);
        }

        Component name() {
            return switch (resource) {
                case FlowResource.Item item -> item.stack().getHoverName();
                case FlowResource.Fluid fluid -> fluid.stack().getHoverName();
                case FlowResource.Chemical chemical -> MekanismCompat.getChemicalTextComponent(chemical.id());
                case null -> typeName(type);
            };
        }

        boolean passes(ItemStack[] filters, FilterMode mode, HolderLookup.Provider provider,
                FilterItemData.ReadCache cache, int inventorySlot) {
            return switch (resource) {
                case FlowResource.Item item -> FilterLogic.matchesItemInSlot(filters, mode, item.stack(), provider,
                        null, cache, inventorySlot);
                case FlowResource.Fluid fluid -> FilterLogic.matchesFluid(filters, mode, fluid.stack(), provider,
                        cache);
                case FlowResource.Chemical chemical -> FilterLogic.matchesChemical(filters, mode, chemical.id(),
                        cache);
                case null -> true;
            };
        }

        @Nullable
        IoSide entrySide(ItemStack[] filters, HolderLookup.Provider provider, FilterItemData.ReadCache cache,
                int inventorySlot) {
            return switch (resource) {
                case FlowResource.Item item -> FilterLogic.itemSide(filters, item.stack(), provider, null, cache,
                        inventorySlot);
                case FlowResource.Fluid fluid -> FilterLogic.fluidSide(filters, fluid.stack(), cache);
                case FlowResource.Chemical chemical -> FilterLogic.chemicalSide(filters, chemical.id(), cache);
                case null -> null;
            };
        }
    }

    public interface Reader {
        int size();

        @Nullable
        Held at(int index);

        // Contents cannot go back in
        default boolean isOutput(int index) {
            return false;
        }
    }

    private StorageContents() {
    }

    static Component typeName(ChannelType type) {
        return Component.translatable(
                "gui.logisticsnetworks.channel_type." + type.name().toLowerCase(Locale.ROOT));
    }

    @Nullable
    static Reader open(LogisticsNodeEntity node, ChannelType type, IoSide side, boolean sending, boolean direct,
            TransferCapabilityCache caps) {
        ServerLevel level = (ServerLevel) node.level();
        boolean mounted = node.isMountedOnCreate();
        return switch (type) {
            case ITEM -> items(sending ? caps.findItemExportHandler(node, side, direct)
                    : caps.findItemImportHandler(node, side, direct));
            case FLUID -> fluids(sending ? caps.findFluidExportHandler(node, side, true)
                    : caps.findFluidImportHandler(node, side, true));
            case ENERGY -> mounted ? null : energy(caps.findEnergyHandler(level, node.getAttachedPos(), side));
            case CHEMICAL -> mounted || !MekanismCompat.isLoaded() ? null
                    : ChemicalContents.open(node, side, sending, caps);
            case SOURCE -> mounted || !ArsCompat.isLoaded() ? null : source(node, side);
        };
    }

    // Resources this block can hold
    static int types(LogisticsNodeEntity node, boolean sending, TransferCapabilityCache caps) {
        int types = 0;
        for (ChannelType type : ChannelType.values()) {
            for (IoSide side : IoSide.values()) {
                if (side != IoSide.NONE && open(node, type, side, sending, true, caps) != null) {
                    types |= type.bit();
                    break;
                }
            }
        }
        return types;
    }

    // Faces whose storage passes test
    static List<IoSide> faces(Predicate<IoSide> test) {
        List<IoSide> faces = new ArrayList<>();
        for (IoSide side : IoSide.values()) {
            if (side.direction() != null && test.test(side)) faces.add(side);
        }
        return faces;
    }

    static boolean hasOutput(@Nullable Reader reader) {
        if (reader == null) return false;
        int size = Math.min(reader.size(), SLICE);
        for (int i = 0; i < size; i++) {
            Held held = reader.at(i);
            if (held != null && held.extractable() && !held.banned() && reader.isOutput(i)) return true;
        }
        return false;
    }

    static boolean accepts(ScanLane receiver, IoSide side, Held held, TransferCapabilityCache caps) {
        int amount = (int) held.amount();
        LogisticsNodeEntity node = receiver.node;
        ServerLevel level = receiver.level();
        return switch (held.type()) {
            case ITEM -> acceptsItem(receiver, side, ((FlowResource.Item) held.resource()).stack().copy(), caps);
            case FLUID -> {
                IFluidHandler handler = caps.findFluidImportHandler(node, side, true);
                FluidStack stack = ((FlowResource.Fluid) held.resource()).stack().copyWithAmount(amount);
                yield handler != null && handler.fill(stack, IFluidHandler.FluidAction.SIMULATE) > 0;
            }
            case ENERGY -> {
                IEnergyStorage handler = caps.findEnergyHandler(level, node.getAttachedPos(), side);
                yield handler != null && handler.canReceive() && handler.receiveEnergy(amount, true) > 0;
            }
            case CHEMICAL -> ChemicalContents.accepts(node, side, ((FlowResource.Chemical) held.resource()).id(),
                    amount, caps);
            case SOURCE -> {
                var end = TransferEngine.sourceEnd(node, side);
                yield end != null && end.receive(amount, true) > 0;
            }
        };
    }

    // Valid slot, maybe full
    static boolean fits(ScanLane receiver, Held held, TransferCapabilityCache caps) {
        IoSide side = receiver.channel.getIoSide();
        return switch (held.type()) {
            case ITEM -> {
                IItemHandler handler = caps.findItemImportHandler(receiver.node, side, true);
                ItemStack stack = ((FlowResource.Item) held.resource()).stack();
                yield handler != null && IntStream.range(0, handler.getSlots())
                        .anyMatch(slot -> handler.isItemValid(slot, stack));
            }
            case FLUID -> {
                IFluidHandler handler = caps.findFluidImportHandler(receiver.node, side, true);
                FluidStack stack = ((FlowResource.Fluid) held.resource()).stack();
                yield handler != null && IntStream.range(0, handler.getTanks())
                        .anyMatch(tank -> handler.isFluidValid(tank, stack));
            }
            case ENERGY -> {
                IEnergyStorage handler = caps.findEnergyHandler(receiver.level(), receiver.node.getAttachedPos(), side);
                yield handler != null && handler.canReceive();
            }
            case CHEMICAL -> ChemicalContents.fits(receiver.node, side,
                    ((FlowResource.Chemical) held.resource()).id(), caps);
            case SOURCE -> true;
        };
    }

    private static boolean acceptsItem(ScanLane receiver, IoSide side, ItemStack stack, TransferCapabilityCache caps) {
        ItemStack[] filters = receiver.channel.getFilterItems();
        FilterItemData.ReadCache cache = caps.filterCache();
        boolean mapped = FilterLogic.hasConfiguredSlotMapping(filters, cache);
        IItemHandler handler = caps.findItemImportHandler(receiver.node, side, !mapped);
        if (handler == null) return false;
        if (!mapped) {
            return TransferEngine.insertItemWithAllowedSlots(handler, caps.findBulkItemHandler(receiver.node, handler),
                    stack, true, null).isEmpty();
        }
        boolean[] slots = TransferEngine.computeImportAllowedSlots(handler, filters, receiver.channel.getFilterMode(),
                stack, receiver.node.registryAccess(), null, cache);
        return slots != null && TransferEngine.insertItemWithAllowedSlots(handler, null, stack, true, slots).isEmpty();
    }

    @Nullable
    private static Reader items(@Nullable IItemHandler handler) {
        return handler == null ? null : new Reader() {
            @Override
            public int size() {
                return handler.getSlots();
            }

            @Override
            public Held at(int slot) {
                ItemStack stack = handler.getStackInSlot(slot);
                return stack.isEmpty() ? null : new Held(ChannelType.ITEM, new FlowResource.Item(stack), slot,
                        stack.getCount(), !handler.extractItem(slot, 1, true).isEmpty(),
                        stack.is(ModTags.RESOURCE_BLACKLIST_ITEMS));
            }

            @Override
            public boolean isOutput(int slot) {
                return !handler.isItemValid(slot, handler.getStackInSlot(slot));
            }
        };
    }

    @Nullable
    private static Reader fluids(@Nullable IFluidHandler handler) {
        return handler == null ? null : new Reader() {
            @Override
            public int size() {
                return handler.getTanks();
            }

            @Override
            public Held at(int tank) {
                FluidStack stack = handler.getFluidInTank(tank);
                return stack.isEmpty() ? null : new Held(ChannelType.FLUID, new FlowResource.Fluid(stack), tank,
                        stack.getAmount(), !handler.drain(stack.copy(), IFluidHandler.FluidAction.SIMULATE).isEmpty(),
                        stack.is(ModTags.RESOURCE_BLACKLIST_FLUIDS));
            }

            @Override
            public boolean isOutput(int tank) {
                return !handler.isFluidValid(tank, handler.getFluidInTank(tank));
            }
        };
    }

    @Nullable
    private static Reader energy(@Nullable IEnergyStorage handler) {
        return handler == null ? null : single(ChannelType.ENERGY, handler.getEnergyStored(),
                handler.canExtract() ? handler.extractEnergy(PROBE, true) : 0, !handler.canReceive());
    }

    @Nullable
    private static Reader source(LogisticsNodeEntity node, IoSide side) {
        var end = TransferEngine.sourceEnd(node, side);
        if (end == null) return null;
        int offered = end.extract(PROBE, true);
        return single(ChannelType.SOURCE, offered, offered, false);
    }

    private static Reader single(ChannelType type, long stored, long offered, boolean output) {
        Held held = stored <= 0 && offered <= 0 ? null : new Held(type, null, 0,
                Math.max(stored, offered), offered > 0, false);
        return new Reader() {
            @Override
            public int size() {
                return 1;
            }

            @Override
            public Held at(int index) {
                return held;
            }

            @Override
            public boolean isOutput(int index) {
                return output;
            }
        };
    }
}
