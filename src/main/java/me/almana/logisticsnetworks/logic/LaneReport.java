package me.almana.logisticsnetworks.logic;

import me.almana.logisticsnetworks.component.RecipeCardData;
import me.almana.logisticsnetworks.data.ChannelType;
import me.almana.logisticsnetworks.data.FilterMode;
import me.almana.logisticsnetworks.data.IoSide;
import me.almana.logisticsnetworks.data.NetworkProblem.Mark;
import me.almana.logisticsnetworks.data.NetworkProblem.Tab;
import me.almana.logisticsnetworks.data.RedstoneMode;
import me.almana.logisticsnetworks.filter.FilterItemData;
import me.almana.logisticsnetworks.integration.create.CreateCompat;
import me.almana.logisticsnetworks.integration.storage.InterfaceStorageResolution;
import me.almana.logisticsnetworks.integration.storage.LinkedStorage;
import me.almana.logisticsnetworks.logic.StorageContents.Held;
import me.almana.logisticsnetworks.upgrade.NodeUpgradeData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

final class LaneReport implements BooleanSupplier {
    private static final int SAMPLES = 16;

    private final NetworkScan scan;
    private final ScanLane lane;
    private final List<ScanLane> live = new ArrayList<>();
    private final List<Held> passed = new ArrayList<>();
    private final List<Component> passedNames = new ArrayList<>();
    private final List<Held> refused = new ArrayList<>();
    private final String role;
    private ScanLane refuser;
    private boolean begun;
    private boolean changed;
    private boolean offered;
    private boolean sameBlock;
    private boolean accepted;
    private boolean limited;
    private boolean untested;
    private boolean sided;
    private boolean truncated;
    private boolean skipped;
    private int cursor;

    LaneReport(NetworkScan scan, ScanLane lane) {
        this.scan = scan;
        this.lane = lane;
        this.role = lane.sends() ? ".receiver" : ".sender";
    }

    @Override
    public boolean getAsBoolean() {
        if (lane.ok || !lane.node.isActive() || !lane.channel.isEnabled()) return true;
        if (!begun) {
            begun = true;
            if (blocked() || !hasStorage()) return true;
            if (!lane.unsure) {
                boolean contents = !lane.sends() || hasContents();
                return !(findPartners() && contents);
            }
        }
        if (lane.unsure || !lane.running()) {
            waiting("unsure");
            return true;
        }
        if (cursor < live.size()) {
            compare(live.get(cursor++));
            return false;
        }
        conclude();
        return true;
    }

    private void problem(String key, Object... args) {
        scan.report(Tab.PROBLEM, lane, NetworkScan.text(key, args));
    }

    private void waiting(String key, Object... args) {
        scan.report(Tab.WAITING, lane, NetworkScan.text(key, args));
    }

    // Skipped partners might have worked
    private void settle(Tab tab, Component text) {
        boolean doubt = skipped && tab == Tab.PROBLEM;
        scan.report(doubt ? Tab.WAITING : tab, lane, doubt ? noted(text, "partial") : text);
    }

    private static Component noted(Component text, String note) {
        return Component.empty().append(text).append(" ").append(NetworkScan.text(note));
    }

    private boolean blocked() {
        if (lane.types == 0) {
            int chosen = lane.channel.getTypes();
            if (chosen == 0) problem("type.none");
            else if (lane.node.isMountedOnCreate()) problem("type.mounted", types(Mark.BAD, chosen));
            else problem("type.upgrade", types(Mark.BAD, chosen));
        } else if (!TransferEngine.canRunChannel(lane.node, lane.channel)) {
            problem("redstone.mounted");
        } else if (!CreateCompat.isResolved(lane.node)) {
            waiting("contraption");
        } else if (!ScanLane.loaded(lane.node, ScanLane.NEIGHBOR_READS)) {
            waiting("edge");
        } else if (!lane.powered()) {
            String mode = lane.channel.getRedstoneMode() == RedstoneMode.HIGH ? "high" : "low";
            waiting("redstone." + mode, Mark.NAME.on(Component.translatable("gui.logisticsnetworks.redstone_mode." + mode)));
        } else {
            return false;
        }
        return true;
    }

    private boolean opens(int types, IoSide side) {
        for (ChannelType type : ChannelType.listOf(types)) {
            if (StorageContents.open(lane.node, type, side, lane.sends(), true, scan.caps) != null) return true;
        }
        return false;
    }

    private boolean hasStorage() {
        IoSide side = lane.channel.getIoSide();
        if (opens(lane.types, side)) return true;
        if (!lane.node.isMountedOnCreate() && side != IoSide.NONE && TransferCapabilityCache
                .resolveInterface(lane.node, side.direction()).status() == InterfaceStorageResolution.Status.UNAVAILABLE) {
            problem("offline");
            return false;
        }
        List<IoSide> faces = StorageContents.faces(face -> opens(lane.types, face));
        if (!faces.isEmpty()) {
            problem("side.storage", chosenSide(), types(Mark.NAME, lane.types), sides(faces));
            return false;
        }
        int other = 0;
        for (ChannelType type : ChannelType.values()) {
            if (opens(type.bit(), IoSide.ALL)) other |= type.bit();
        }
        if (other == 0) problem("type.no_storage");
        else problem("type.wrong", types(Mark.BAD, lane.types), types(Mark.GOOD, other));
        return false;
    }

    private boolean hasContents() {
        if (!lane.extractable) {
            List<IoSide> faces = StorageContents.faces(face -> ChannelType.listOf(lane.types).stream()
                    .anyMatch(type -> StorageContents.hasOutput(
                            StorageContents.open(lane.node, type, face, true, true, scan.caps))));
            if (!faces.isEmpty()) problem("side.pull", chosenSide(), sides(faces));
            else if (lane.stored) waiting("pull_blocked");
            else waiting(emptyReason());
            return false;
        }
        if (!lane.unbanned) {
            problem("banned");
            return false;
        }
        if (lane.hasCards() && recipeBlocked()) return false;
        if (lane.allowed.isEmpty()) {
            scan.report(Tab.PROBLEM, lane, FilterReason.explain(lane.channel.getFilterItems(),
                    lane.channel.getFilterMode(), lane.rejected, lane.node.registryAccess()));
            return false;
        }
        return true;
    }

    private String emptyReason() {
        IoSide side = lane.channel.getIoSide();
        if (lane.node.isMountedOnCreate() || side == IoSide.NONE || LinkedStorage.resolveInterface(lane.level(),
                lane.node.getAttachedPos(), side.direction()).status() == InterfaceStorageResolution.Status.UNSUPPORTED) {
            return "source_empty";
        }
        return NodeUpgradeData.hasNetworkUpgrade(lane.node) ? "interface.empty" : "interface.upgrade";
    }

    // Loose entries may still move
    private boolean recipeBlocked() {
        if (ChannelType.listOf(lane.types).stream().anyMatch(lane::loose)) return false;
        int off = 0;
        List<Component> missing = List.of();
        for (int card = 0; card < lane.cards.size(); card++) {
            int locked = 0;
            for (RecipeCardData.Kind kind : RecipeSets.kinds(List.of(lane.cards.get(card)))) {
                if (!kind.channel.in(lane.types)) locked |= kind.channel.bit();
            }
            List<Component> needs = locked == 0 ? missing(card) : List.of();
            if (locked == 0 && needs.isEmpty()) return false;
            off |= locked;
            if (missing.isEmpty()) missing = needs;
        }
        if (missing.isEmpty()) problem("recipe.kind", types(Mark.BAD, off));
        else waiting("recipe.missing", Mark.BAD.on(FilterReason.join(missing)));
        return true;
    }

    private List<Component> missing(int card) {
        List<Component> missing = new ArrayList<>();
        List<RecipeCardData.Ingredient> ingredients = lane.cards.get(card).ingredients();
        for (int i = 0; i < ingredients.size(); i++) {
            if (lane.stock[card][i] < ingredients.get(i).count()) {
                missing.add(NetworkScan.text("recipe.need", ingredients.get(i).label(), lane.stock[card][i],
                        ingredients.get(i).count()));
            }
        }
        return missing;
    }

    private boolean findPartners() {
        ScanLane disabled = null;
        ScanLane other = null;
        ScanLane far = null;
        ScanLane stopped = null;
        boolean unsure = false;
        for (ScanLane partner : scan.partners(lane)) {
            if (!partner.node.isActive()) unsure = true;
            else if (!partner.channel.isEnabled()) disabled = partner;
            else if ((partner.types & lane.types) == 0) other = partner;
            else if (!(lane.sends() ? scan.reaches(lane, partner) : scan.reaches(partner, lane))) far = partner;
            else if (!partner.running()) stopped = partner;
            else if (partner.unsure) unsure = true;
            else live.add(partner);
        }
        if (!live.isEmpty()) {
            skipped = unsure || stopped != null || scan.missesPartners(lane);
            return true;
        }
        if (unsure) waiting("unsure");
        else if (stopped != null) waiting("partner.stopped" + role, at(stopped));
        else if (far != null) problem("partner.dimension" + role, scan.hidden(far) ? at(far)
                : Component.empty().append(at(far)).append(", " + far.level().dimension().location().getPath()));
        else if (other != null) mismatch(other);
        else if (disabled != null) problem("partner.disabled" + role, at(disabled),
                Mark.BAD.on(Component.translatable("gui.logisticsnetworks.node.value.disabled")));
        else if (scan.missesPartners(lane)) problem("partner.none_loaded" + role, lane.index);
        else problem("partner.none" + role, lane.index);
        return false;
    }

    private void mismatch(ScanLane other) {
        int chosen = other.channel.getTypes();
        // Same type, upgrade missing
        if ((chosen & lane.types) != 0) {
            problem("partner.upgrade" + role, at(other), types(Mark.BAD, chosen & lane.types));
        } else {
            problem("partner.type" + role, at(other), types(Mark.BAD, chosen), types(Mark.GOOD, lane.types));
        }
    }

    private void compare(ScanLane partner) {
        if (!partner.running()) {
            changed = true;
            return;
        }
        ScanLane sender = lane.sends() ? lane : partner;
        ScanLane receiver = lane.sends() ? partner : lane;
        int types = sender.types & receiver.types;
        int shared = DryRun.shared(sender, receiver, types, scan.caps);
        FilterItemData.ReadCache cache = scan.caps.filterCache();
        boolean limits = sender.hasCards()
                || TransferAmountRules.hasStockFilter(sender.channel.getFilterItems(), cache)
                || TransferAmountRules.hasStockFilter(receiver.channel.getFilterItems(), cache);
        truncated |= (sender.truncated & types) != 0;
        int tries = 0;
        for (Held held : sender.allowed) {
            if (!held.type().in(types)) continue;
            if (held.type().in(shared)) {
                sameBlock = true;
                continue;
            }
            offered = true;
            if (!held.passes(receiver.channel.getFilterItems(), receiver.channel.getFilterMode(),
                    lane.node.registryAccess(), cache, -1)) {
                refuse(sender, receiver, held);
                continue;
            }
            Held batch = held.upTo(NodeUpgradeData.effectiveBatch(sender.channel, held.type(), sender.tier));
            pass(sender, batch);
            if (accepted || tries++ == SAMPLES) {
                untested |= limits;
                return;
            }
            if (sender.hasCards() || accepts(sender, receiver, batch, cache)) {
                accepted = true;
                limited = limits;
            }
        }
    }

    private void pass(ScanLane sender, Held batch) {
        if (passed.size() == SAMPLES) return;
        passed.add(batch);
        passedNames.add(scan.hidden(sender) ? NetworkScan.text("linked.resources") : batch.name());
    }

    private void refuse(ScanLane sender, ScanLane receiver, Held held) {
        if (refuser == null) refuser = receiver;
        if (refused.size() < SAMPLES && refuser == receiver && !scan.hidden(sender)) refused.add(held);
    }

    private boolean accepts(ScanLane sender, ScanLane receiver, Held held, FilterItemData.ReadCache cache) {
        HolderLookup.Provider provider = lane.node.registryAccess();
        IoSide own = receiver.channel.getIoSide();
        IoSide side = held.entrySide(receiver.channel.getFilterItems(), provider, cache, -1);
        if (side == null) side = held.entrySide(sender.channel.getFilterItems(), provider, cache, held.slot());
        if (side == null) side = own;
        sided |= side != own;
        return StorageContents.accepts(receiver, side, held, scan.caps);
    }

    private void conclude() {
        if (changed) waiting("unsure");
        else if (!offered) explainNoOffer();
        else if (passed.isEmpty()) explainRefusal();
        else if (accepted) waiting(limited ? "limited" : "unsure");
        else if (untested) waiting("stuck");
        else if (lane.sends()) waiting("receivers_full");
        else explainFull();
    }

    private void explainNoOffer() {
        if (sameBlock) {
            settle(Tab.PROBLEM, NetworkScan.text("same_block"));
        } else if (lane.sends()) {
            settle(Tab.PROBLEM, NetworkScan.text("partner.nothing", types(Mark.BAD, ChannelType.maskOf(
                    lane.allowed.stream().map(Held::type).toList()))));
        } else {
            waiting("senders_empty");
        }
    }

    private void explainRefusal() {
        if (refused.isEmpty()) {
            waiting("linked.refused");
            return;
        }
        ItemStack[] filters = refuser.channel.getFilterItems();
        FilterMode mode = refuser.channel.getFilterMode();
        List<Held> samples = refused.stream().map(LaneReport::anySlot).toList();
        HolderLookup.Provider provider = lane.node.registryAccess();
        boolean definite = lane.sends() || FilterReason.rule(filters, mode, samples, provider) != null;
        Component text = scan.hidden(refuser) ? NetworkScan.text("linked.filter")
                : FilterReason.explain(filters, mode, samples, provider);
        if (lane.sends()) text = NetworkScan.text("filter.receivers", at(refuser), text);
        settle(definite ? Tab.PROBLEM : Tab.WAITING, truncated ? noted(text, "truncated") : text);
    }

    private void explainFull() {
        // More samples might still fit
        boolean vague = sided || passed.size() == SAMPLES
                || passed.stream().anyMatch(held -> StorageContents.fits(lane, held, scan.caps));
        List<IoSide> faces = vague ? List.of() : StorageContents.faces(face -> passed.stream()
                .anyMatch(held -> StorageContents.accepts(lane, face, held, scan.caps)));
        if (faces.isEmpty()) waiting("full", Mark.NAME.on(FilterReason.join(passedNames)));
        else settle(Tab.PROBLEM, NetworkScan.text("side.push", chosenSide(), sides(faces)));
    }

    // Sender slot means nothing here
    private static Held anySlot(Held held) {
        return new Held(held.type(), held.resource(), -1, held.amount(), held.extractable(), held.banned());
    }

    private Component at(ScanLane partner) {
        if (scan.hidden(partner)) return NetworkScan.text("linked.node");
        BlockPos pos = partner.node.getAttachedPos();
        return Mark.POS.on(pos.getX() + ", " + pos.getY() + ", " + pos.getZ());
    }

    private static Component types(Mark mark, int mask) {
        return mark.on(NetworkScan.types(mask));
    }

    private Component chosenSide() {
        return Mark.BAD.on(sideName(lane.channel.getIoSide()));
    }

    private static Component sideName(IoSide side) {
        return Component.translatable("gui.logisticsnetworks.direction." + side.key());
    }

    private static Component sides(List<IoSide> sides) {
        return Mark.GOOD.on(ComponentUtils.formatList(
                sides.stream().map(LaneReport::sideName).toList(), Component.literal(", ")));
    }
}
