package me.almana.logisticsnetworks.logic;

import me.almana.logisticsnetworks.data.ChannelData;
import me.almana.logisticsnetworks.data.LogisticsNetwork;
import me.almana.logisticsnetworks.data.NetworkFix;
import me.almana.logisticsnetworks.data.NetworkFix.Kind;
import me.almana.logisticsnetworks.entity.LogisticsNodeEntity;
import me.almana.logisticsnetworks.integration.create.CreateCompat;
import me.almana.logisticsnetworks.integration.storage.LinkedStorage;
import me.almana.logisticsnetworks.integration.storage.StorageAccess;
import me.almana.logisticsnetworks.integration.storage.StorageAction;
import me.almana.logisticsnetworks.integration.storage.StorageInventory;
import me.almana.logisticsnetworks.integration.storage.StorageLink;
import me.almana.logisticsnetworks.network.ServerPayloadHandler;
import me.almana.logisticsnetworks.registration.ModTags;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

// Applies one problem's fixes
final class NetworkRepair {
    private final ServerPlayer player;
    private final LogisticsNetwork network;
    private final List<Component> notes = new ArrayList<>();
    // The shown results are outdated
    private boolean stale;

    NetworkRepair(ServerPlayer player, LogisticsNetwork network) {
        this.player = player;
        this.network = network;
    }

    List<Component> notes() {
        return notes;
    }

    boolean stale() {
        return stale;
    }

    void apply(NetworkFix fix) {
        LogisticsNodeEntity node = editable(fix);
        if (node == null) return;
        Item upgrade = fix.key().kind().upgrade();
        if (upgrade != null) install(node, upgrade);
        else if (fix.wanted() != null) configure(node, fix);
    }

    boolean openFilter(NetworkFix fix) {
        LogisticsNodeEntity node = editable(fix);
        if (node == null || fix.key().kind() != Kind.FILTER) return false;
        ChannelData channel = node.getChannel(fix.key().channel());
        if (!channel.hasFilterableType() || !channel.getFilterItem(fix.filterSlot()).is(ModTags.FILTERS)) {
            notes.add(text("changed", at(node)));
            stale = true;
            return false;
        }
        ServerPayloadHandler.openNodeFilter(player, node, fix.key().channel(), fix.filterSlot(), null);
        return true;
    }

    @Nullable
    private LogisticsNodeEntity editable(NetworkFix fix) {
        LogisticsNodeEntity node = TransferEngine.findNode(player.getServer(), fix.key().node(), null);
        if (node == null || !node.isActive() || !network.getId().equals(node.getNetworkId())) {
            stale = true;
            return null;
        }
        if (node.isOwnedBy(player)) return node;
        notes.add(text("denied", at(node)));
        return null;
    }

    private void configure(LogisticsNodeEntity node, NetworkFix fix) {
        int index = fix.key().channel();
        ChannelData channel = node.getChannel(index);
        if (!fix.seen().sameSettings(channel)) {
            notes.add(text("changed", at(node)));
            stale = true;
            return;
        }
        if (fix.labelWorks()) {
            notes.add(text("label", at(node), index, node.getNodeLabel()));
            return;
        }
        channel.copyFrom(fix.wanted());
        ServerPayloadHandler.sendChannelSyncToViewers(node, index, channel);
        ServerPayloadHandler.propagateToLabelGroup(node, index);
        ServerPayloadHandler.invalidateNetwork(node);
        stale = true;
        notes.add(switch (fix.key().kind()) {
            case TYPES -> text("types", at(node), index, NetworkScan.types(channel.getTypes()));
            case SIDE -> text("side", at(node), index, LaneReport.sideName(channel.getIoSide()));
            case REDSTONE -> text("redstone", at(node), index,
                    Component.translatable("gui.logisticsnetworks.redstone_mode.ignored"));
            case ENABLE -> text("enabled", at(node), index);
            default -> text("filter", at(node), index);
        });
    }

    private void install(LogisticsNodeEntity node, Item upgrade) {
        List<ItemStack> original = LabelUpgradeSync.snapshotUpgrades(node);
        if (has(original, upgrade)) {
            stale = true;
            return;
        }
        if (LabelUpgradeSync.isPending(node) || LinkedStorage.isUpgradeCraftingPending(node)) {
            notes.add(text("pending", at(node)));
            return;
        }
        Component name = upgrade.getDescription();
        int slot = LinkedStorage.findUpgradeSlot(original, -1, upgrade);
        if (slot < 0) {
            notes.add(text("no_slot", at(node), name));
            return;
        }
        StorageLink link = LinkedStorage.findAccessibleLink(player, null);
        ItemStack stack = take(link, upgrade);
        if (stack.isEmpty()) {
            notes.add(text("missing", name, at(node)));
            return;
        }
        node.setUpgradeItem(slot, stack);
        LabelUpgradeSync.synchronizeMenuClose(player, node, original, link);
        // Label sync may roll back
        if (has(LabelUpgradeSync.snapshotUpgrades(node), upgrade)) {
            stale = true;
            notes.add(text("installed", at(node), name));
        } else {
            notes.add(text("label_upgrades", name, node.getNodeLabel()));
        }
    }

    private static boolean has(List<ItemStack> upgrades, Item upgrade) {
        return upgrades.stream().anyMatch(stack -> stack.is(upgrade));
    }

    private ItemStack take(@Nullable StorageLink link, Item upgrade) {
        List<ItemStack> carried = StorageInventory.reserve(player.getInventory(), upgrade.getDefaultInstance(), 1, -1);
        if (!carried.isEmpty()) return carried.getFirst();
        StorageAccess access = link == null ? null : LinkedStorage.resolve(player.serverLevel(), link);
        return access == null || !access.allows(player, StorageAction.EXTRACT) ? ItemStack.EMPTY
                : access.extractOne(upgrade, player);
    }

    private static MutableComponent text(String key, Object... args) {
        return Component.translatable("message.logisticsnetworks.debug.fix." + key, args);
    }

    private static Component at(LogisticsNodeEntity node) {
        MutableComponent name = CreateCompat.getAttachedBlockState(node).getBlock().getName();
        if (!node.getNodeLabel().isEmpty()) name.append(" \"" + node.getNodeLabel() + "\"");
        return text("at", name, node.getAttachedPos().toShortString());
    }
}
