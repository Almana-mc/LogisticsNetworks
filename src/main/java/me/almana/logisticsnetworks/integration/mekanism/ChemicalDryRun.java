package me.almana.logisticsnetworks.integration.mekanism;

import me.almana.logisticsnetworks.data.ChannelData;
import me.almana.logisticsnetworks.data.IoSide;
import me.almana.logisticsnetworks.entity.LogisticsNodeEntity;
import me.almana.logisticsnetworks.filter.FilterItemData;
import me.almana.logisticsnetworks.logic.EntryFaces;
import me.almana.logisticsnetworks.logic.FilterLogic;
import me.almana.logisticsnetworks.logic.TransferCapabilityCache;
import mekanism.api.Action;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;

public final class ChemicalDryRun {

    private ChemicalDryRun() {
    }

    public static boolean moves(LogisticsNodeEntity from, ChannelData sender, LogisticsNodeEntity to,
            ChannelData receiver, long limit, TransferCapabilityCache caps) {
        FilterItemData.ReadCache cache = caps.filterCache();
        IoSide side = receiver.getIoSide();
        IChemicalHandler source = caps.findChemicalHandler(from, sender.getIoSide(), true);
        IChemicalHandler target = caps.findChemicalHandler(to, side, false);
        if (source == null || target == null || DirectChemicalHandler.shareNetwork(source, target)) return false;
        boolean imports = FilterLogic.hasConfiguredEntrySides(receiver.getFilterItems(), cache);
        boolean exports = FilterLogic.hasConfiguredEntrySides(sender.getFilterItems(), cache);
        EntryFaces<IChemicalHandler> faces = !imports && !exports ? null
                : new EntryFaces<>(side, imports, exports, wanted -> {
                    IChemicalHandler face = caps.findChemicalHandler(to, wanted, false);
                    return face == null || DirectChemicalHandler.shareNetwork(source, face) ? null : dry(face);
                });
        return ChemicalTransferHelper.transferBetween(dry(source), dry(target), limit, sender.getFilterItems(),
                sender.getFilterMode(), receiver.getFilterItems(), receiver.getFilterMode(), cache, null, null,
                faces) > 0;
    }

    public static boolean shared(LogisticsNodeEntity from, IoSide out, LogisticsNodeEntity to, IoSide in,
            TransferCapabilityCache caps) {
        return DirectChemicalHandler.shareNetwork(caps.findChemicalHandler(from, out, true),
                caps.findChemicalHandler(to, in, false));
    }

    public static IChemicalHandler dry(IChemicalHandler real) {
        return new Dry(real);
    }

    record Dry(IChemicalHandler real) implements IChemicalHandler {
        @Override
        public int getChemicalTanks() {
            return real.getChemicalTanks();
        }

        @Override
        public ChemicalStack getChemicalInTank(int tank) {
            return real.getChemicalInTank(tank);
        }

        @Override
        public void setChemicalInTank(int tank, ChemicalStack stack) {
        }

        @Override
        public long getChemicalTankCapacity(int tank) {
            return real.getChemicalTankCapacity(tank);
        }

        @Override
        public boolean isValid(int tank, ChemicalStack stack) {
            return real.isValid(tank, stack);
        }

        @Override
        public ChemicalStack insertChemical(int tank, ChemicalStack stack, Action action) {
            return real.insertChemical(tank, stack, Action.SIMULATE);
        }

        @Override
        public ChemicalStack insertChemical(ChemicalStack stack, Action action) {
            return real.insertChemical(stack, Action.SIMULATE);
        }

        @Override
        public ChemicalStack extractChemical(int tank, long amount, Action action) {
            return real.extractChemical(tank, amount, Action.SIMULATE);
        }
    }
}
