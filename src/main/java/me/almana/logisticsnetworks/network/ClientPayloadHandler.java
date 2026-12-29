package me.almana.logisticsnetworks.network;

import me.almana.logisticsnetworks.Config;
import me.almana.logisticsnetworks.client.screen.ComputerScreen;
import me.almana.logisticsnetworks.client.screen.ClipboardScreen;
import me.almana.logisticsnetworks.client.screen.FilterScreen;
import me.almana.logisticsnetworks.client.screen.MassPlacementScreen;
import me.almana.logisticsnetworks.client.screen.NetworkDebugScreen;
import me.almana.logisticsnetworks.client.screen.NodeEditorScreen;
import me.almana.logisticsnetworks.client.screen.NodeGraphScreen;
import me.almana.logisticsnetworks.client.screen.ServerRackScreen;
import me.almana.logisticsnetworks.client.QueuedNodePlacementRenderer;
import me.almana.logisticsnetworks.data.ChannelData;
import me.almana.logisticsnetworks.menu.NodeMenu;
import me.almana.logisticsnetworks.menu.FilterMenu;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public class ClientPayloadHandler {

    private static final Logger LOGGER = LogUtils.getLogger();

    public static void handleSyncNetworkList(SyncNetworkListPayload payload, IPayloadContext context) {
        if (Config.debugMode) {
            LOGGER.debug("Received SyncNetworkListPayload with {} networks", payload.networks().size());
        }
        context.enqueueWork(() -> {
            var screen = Minecraft.getInstance().screen;
            if (Config.debugMode) {
                LOGGER.debug("Current screen: {}", screen != null ? screen.getClass().getSimpleName() : "null");
            }
            if (screen instanceof NodeEditorScreen<?> nodeScreen) {
                if (Config.debugMode) LOGGER.debug("Passing to NodeScreen");
                nodeScreen.receiveNetworkList(payload.networks());
            } else if (screen instanceof ComputerScreen computerScreen) {
                if (Config.debugMode) LOGGER.debug("Passing to ComputerScreen");
                computerScreen.receiveNetworkList(payload.networks());
            } else if (screen instanceof ClipboardScreen clipboardScreen) {
                clipboardScreen.receiveNetworkList(payload.networks());
            } else if (screen instanceof ServerRackScreen rackScreen) {
                rackScreen.receiveNetworkList(payload.networks());
            } else {
                if (Config.debugMode) LOGGER.debug("Screen is not NodeScreen or ComputerScreen, ignoring");
            }
        });
    }

    public static void handleSyncServerRack(SyncServerRackPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (Minecraft.getInstance().screen instanceof ServerRackScreen screen) {
                screen.receiveState(payload);
            }
        });
    }

    public static void handleSyncNetworkScan(SyncNetworkScanPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> NetworkDebugScreen.receive(payload));
    }

    public static void handleSyncNetworkGraph(SyncNetworkGraphPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (Minecraft.getInstance().screen instanceof NodeGraphScreen screen) {
                screen.receiveGraph(payload);
            }
        });
    }

    public static void handleGraphLabelPreview(GraphLabelPreviewPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (Minecraft.getInstance().screen instanceof NodeGraphScreen screen) {
                screen.receiveLabelPreview(payload);
            }
        });
    }

    public static void handleSyncNetworkNodes(SyncNetworkNodesPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            var screen = Minecraft.getInstance().screen;
            if (screen instanceof ComputerScreen computerScreen) {
                computerScreen.receiveNetworkNodes(payload.networkId(), payload.nodes());
            }
        });
    }

    public static void handleSyncNetworkLabels(SyncNetworkLabelsPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            var screen = Minecraft.getInstance().screen;
            if (screen instanceof NodeEditorScreen<?> nodeScreen) {
                nodeScreen.receiveNetworkLabels(payload.labels());
            } else if (screen instanceof ClipboardScreen clipboardScreen) {
                clipboardScreen.receiveNetworkLabels(payload.labels());
            }
        });
    }

    public static void handleSyncTelemetry(SyncTelemetryPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            var screen = Minecraft.getInstance().screen;
            if (screen instanceof ComputerScreen computerScreen) {
                computerScreen.receiveTelemetry(payload);
            }
        });
    }

    public static void handleSyncChannelList(SyncChannelListPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            var screen = Minecraft.getInstance().screen;
            if (screen instanceof ComputerScreen computerScreen) {
                computerScreen.receiveChannelList(payload);
            } else if (screen instanceof ClipboardScreen clipboardScreen) {
                clipboardScreen.receiveChannelList(payload.networkId(), payload.channelNames());
            }
        });
    }

    public static void handleSyncNetworkExport(SyncNetworkExportPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            var screen = Minecraft.getInstance().screen;
            if (screen instanceof ComputerScreen computerScreen) {
                computerScreen.receiveNetworkExport(payload);
            }
        });
    }

    public static void handleSyncMassPlacementChoices(SyncMassPlacementChoicesPayload payload,
            IPayloadContext context) {
        context.enqueueWork(() -> {
            var screen = Minecraft.getInstance().screen;
            if (screen instanceof MassPlacementScreen massPlacementScreen
                    && massPlacementScreen.hasContainerId(payload.containerId())) {
                massPlacementScreen.receiveBlockChoices(payload.choices(), payload.maxNodes());
            }
        });
    }

    public static void handleSyncMassPlacementRequirements(SyncMassPlacementRequirementsPayload payload,
                                                            IPayloadContext context) {
        context.enqueueWork(() -> {
            var screen = Minecraft.getInstance().screen;
            if (screen instanceof MassPlacementScreen massPlacementScreen
                    && massPlacementScreen.hasContainerId(payload.containerId())) {
                massPlacementScreen.receiveRequirements(payload.requirements(), payload.pending());
            }
        });
    }

    public static void handleSyncStorageUpgradeCatalog(SyncStorageUpgradeCatalogPayload payload,
                                                   IPayloadContext context) {
        context.enqueueWork(() -> {
            if (Minecraft.getInstance().screen instanceof NodeEditorScreen<?> screen) {
                screen.receiveStorageUpgradeCatalog(payload);
            }
        });
    }

    public static void handleSyncQueuedNodePlacement(SyncQueuedNodePlacementPayload payload,
                                                      IPayloadContext context) {
        context.enqueueWork(() -> QueuedNodePlacementRenderer.update(payload));
    }

    public static void handleSyncChannelData(SyncChannelDataPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            var player = Minecraft.getInstance().player;
            if (player == null)
                return;
            if (player.containerMenu instanceof NodeMenu menu && menu.getNodeId() == payload.entityId()) {
                ChannelData channel = menu.getNode().getChannel(payload.channelIndex());
                if (channel != null) {
                    channel.copyFrom(payload.channelData());
                }
            }
        });
    }

    public static void handleSyncFilterScanResult(SyncFilterScanResultPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            var minecraft = Minecraft.getInstance();
            if (minecraft.player != null
                    && minecraft.player.containerMenu instanceof FilterMenu menu
                    && minecraft.screen instanceof FilterScreen screen
                    && menu.canScanAttachedStorage()) {
                menu.applySyncedFilter(payload.filter());
                screen.showScanResult(payload.added(), payload.storageFound(), payload.filterFull());
            }
        });
    }
}
