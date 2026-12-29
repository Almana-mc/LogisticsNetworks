package me.almana.logisticsnetworks.integration.mekanism;

import me.almana.logisticsnetworks.data.ChannelType;
import me.almana.logisticsnetworks.data.FlowResource;
import me.almana.logisticsnetworks.data.IoSide;
import me.almana.logisticsnetworks.entity.LogisticsNodeEntity;
import me.almana.logisticsnetworks.logic.StorageContents.Held;
import me.almana.logisticsnetworks.logic.StorageContents.Reader;
import me.almana.logisticsnetworks.logic.TransferCapabilityCache;
import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.stream.IntStream;

public final class ChemicalContents {

    private ChemicalContents() {
    }

    @Nullable
    public static Reader open(LogisticsNodeEntity node, IoSide side, boolean sending, TransferCapabilityCache caps) {
        IChemicalHandler handler = caps.findChemicalHandler(node, side, sending);
        return handler == null ? null : new Reader() {
            @Override
            public int size() {
                return handler.getChemicalTanks();
            }

            @Override
            public Held at(int tank) {
                ChemicalStack stack = handler.getChemicalInTank(tank);
                String id = ChemicalTransferHelper.getChemicalId(stack);
                return stack.isEmpty() || id == null ? null : new Held(ChannelType.CHEMICAL,
                        new FlowResource.Chemical(id), tank, stack.getAmount(),
                        !handler.extractChemical(tank, stack.getAmount(), Action.SIMULATE).isEmpty(),
                        stack.is(ChemicalTransferHelper.RESOURCE_BLACKLIST_CHEMICALS));
            }

            @Override
            public boolean isOutput(int tank) {
                return !handler.isValid(tank, handler.getChemicalInTank(tank));
            }
        };
    }

    public static boolean accepts(LogisticsNodeEntity node, IoSide side, String id, long amount,
            TransferCapabilityCache caps) {
        IChemicalHandler handler = caps.findChemicalHandler(node, side, false);
        if (handler == null) return false;
        return handler.insertChemical(stack(id, amount), Action.SIMULATE).getAmount() < amount;
    }

    public static boolean fits(LogisticsNodeEntity node, IoSide side, String id, TransferCapabilityCache caps) {
        IChemicalHandler handler = caps.findChemicalHandler(node, side, false);
        return handler != null && IntStream.range(0, handler.getChemicalTanks())
                .anyMatch(tank -> handler.isValid(tank, stack(id, 1)));
    }

    private static ChemicalStack stack(String id, long amount) {
        return new ChemicalStack(MekanismAPI.CHEMICAL_REGISTRY.get(ResourceLocation.parse(id)), amount);
    }
}
