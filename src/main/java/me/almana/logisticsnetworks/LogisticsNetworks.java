package me.almana.logisticsnetworks;

import me.almana.logisticsnetworks.network.GraphPayloadHandler;
import me.almana.logisticsnetworks.network.SetRecipeCardPayload;
import me.almana.logisticsnetworks.network.ConfirmGraphLabelsPayload;
import me.almana.logisticsnetworks.network.GraphLabelPreviewPayload;
import me.almana.logisticsnetworks.network.PreviewGraphLabelsPayload;
import me.almana.logisticsnetworks.network.RequestOpenGraphPayload;
import me.almana.logisticsnetworks.network.RequestNetworkGraphPayload;
import me.almana.logisticsnetworks.network.MoveGraphVertexPayload;
import me.almana.logisticsnetworks.network.MoveGraphVerticesPayload;
import me.almana.logisticsnetworks.network.SetNodeLabelsPayload;
import me.almana.logisticsnetworks.network.SetWrenchModePayload;
import me.almana.logisticsnetworks.network.ResetGraphLayoutPayload;
import me.almana.logisticsnetworks.network.ReturnToComputerPayload;
import me.almana.logisticsnetworks.network.SyncNetworkGraphPayload;

import me.almana.logisticsnetworks.network.AssignNetworkPayload;
import me.almana.logisticsnetworks.network.ClientPayloadHandler;
import me.almana.logisticsnetworks.network.CopyPasteConnectedPayload;
import me.almana.logisticsnetworks.network.CycleWrenchModePayload;
import me.almana.logisticsnetworks.network.DeleteNetworkLabelPayload;
import me.almana.logisticsnetworks.network.DeleteNetworkPayload;
import me.almana.logisticsnetworks.network.ModifyFilterModPayload;
import me.almana.logisticsnetworks.network.MassSelectConnectedPayload;
import me.almana.logisticsnetworks.network.SelectNodeChannelPayload;
import me.almana.logisticsnetworks.network.ServerPayloadHandler;
import me.almana.logisticsnetworks.network.SetChannelFilterItemPayload;
import me.almana.logisticsnetworks.network.AddNodeFilterItemPayload;
import me.almana.logisticsnetworks.network.SetDefaultNodeVisibilityPayload;
import me.almana.logisticsnetworks.network.SetFilterEntryAmountPayload;
import me.almana.logisticsnetworks.network.SetFilterEntryDurabilityPayload;
import me.almana.logisticsnetworks.network.SetFilterEntryEnchantedPayload;
import me.almana.logisticsnetworks.network.SetFilterEntryNbtPayload;
import me.almana.logisticsnetworks.network.SetFilterEntrySidePayload;
import me.almana.logisticsnetworks.network.SetFilterEntrySlotMappingPayload;
import me.almana.logisticsnetworks.network.SetFilterEntryTagPayload;
import me.almana.logisticsnetworks.network.SetChannelNamePayload;
import me.almana.logisticsnetworks.network.NetworkScanActionPayload;
import me.almana.logisticsnetworks.network.OpenNodeMenuPayload;
import me.almana.logisticsnetworks.network.OpenNodeFilterPayload;
import me.almana.logisticsnetworks.network.SetFilterFluidEntryPayload;
import me.almana.logisticsnetworks.network.SetFilterItemEntryPayload;
import me.almana.logisticsnetworks.network.SetFilterChemicalEntryPayload;
import me.almana.logisticsnetworks.network.ApplyPatternPayload;
import me.almana.logisticsnetworks.network.InstallStorageUpgradePayload;
import me.almana.logisticsnetworks.network.RenameNetworkPayload;
import me.almana.logisticsnetworks.network.SetNetworkColorPayload;
import me.almana.logisticsnetworks.network.SetWrenchColorsPayload;
import me.almana.logisticsnetworks.network.SetWrenchFlowPayload;
import me.almana.logisticsnetworks.network.RequestChannelListPayload;
import me.almana.logisticsnetworks.network.RequestStorageUpgradeCatalogPayload;
import me.almana.logisticsnetworks.network.RequestNetworkLabelsPayload;
import me.almana.logisticsnetworks.network.RequestNetworkNodesPayload;
import me.almana.logisticsnetworks.network.RequestOpenNodeSettingsPayload;
import me.almana.logisticsnetworks.network.RequestNetworkExportPayload;
import me.almana.logisticsnetworks.network.SetComputerWrenchClipboardPayload;
import me.almana.logisticsnetworks.network.SetNetworkNodesVisibilityPayload;
import me.almana.logisticsnetworks.network.SetNodeLabelPayload;
import me.almana.logisticsnetworks.network.OpenFilterInSlotPayload;
import me.almana.logisticsnetworks.network.SetNameFilterPayload;
import me.almana.logisticsnetworks.network.ScanAttachedStoragePayload;
import me.almana.logisticsnetworks.network.SubscribeTelemetryPayload;
import me.almana.logisticsnetworks.network.SyncNetworkListPayload;
import me.almana.logisticsnetworks.network.SyncChannelDataPayload;
import me.almana.logisticsnetworks.network.SyncChannelListPayload;
import me.almana.logisticsnetworks.network.SyncServerRackPayload;
import me.almana.logisticsnetworks.network.SyncNetworkExportPayload;
import me.almana.logisticsnetworks.network.SyncMassPlacementChoicesPayload;
import me.almana.logisticsnetworks.network.SyncMassPlacementRequirementsPayload;
import me.almana.logisticsnetworks.network.SyncStorageUpgradeCatalogPayload;
import me.almana.logisticsnetworks.network.SyncQueuedNodePlacementPayload;
import me.almana.logisticsnetworks.network.SyncTelemetryPayload;
import me.almana.logisticsnetworks.network.SyncFilterScanResultPayload;
import me.almana.logisticsnetworks.network.SyncNetworkLabelsPayload;
import me.almana.logisticsnetworks.network.SyncNetworkNodesPayload;
import me.almana.logisticsnetworks.network.SyncNetworkScanPayload;
import me.almana.logisticsnetworks.network.SyncModifierKeysPayload;
import me.almana.logisticsnetworks.network.ToggleNodeVisibilityPayload;
import me.almana.logisticsnetworks.network.ToggleComputerPinnedNetworkPayload;
import me.almana.logisticsnetworks.network.ToggleNetworkLabelHighlightPayload;
import me.almana.logisticsnetworks.network.ToggleNetworkNodeHighlightPayload;
import me.almana.logisticsnetworks.network.ToggleWornWrenchPayload;
import me.almana.logisticsnetworks.network.UpdateChannelPayload;
import me.almana.logisticsnetworks.network.UseWornWrenchPayload;
import me.almana.logisticsnetworks.network.UpdateServerRackPayload;
import me.almana.logisticsnetworks.network.ToggleNetworkFavoritePayload;
import me.almana.logisticsnetworks.client.ConfigScreenRegistrar;
import me.almana.logisticsnetworks.integration.computercraft.ComputerPeripheral;
import me.almana.logisticsnetworks.integration.storage.LinkedStorage;
import me.almana.logisticsnetworks.filter.TooltipLines;
import me.almana.logisticsnetworks.logic.async.AsyncTransferRuntime;
import me.almana.logisticsnetworks.logic.async.ThreadGuard;
import me.almana.logisticsnetworks.registration.Registration;
import me.almana.logisticsnetworks.upgrade.UpgradeLimitsConfig;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

@Mod(LogisticsNetworks.MOD_ID)
@EventBusSubscriber(modid = LogisticsNetworks.MOD_ID)
public class LogisticsNetworks {

        public static final String MOD_ID = "logisticsnetworks";

        public LogisticsNetworks(IEventBus modBus) {
                Registration.init(modBus);
                modBus.addListener(this::registerPayloads);
                modBus.addListener(this::commonSetup);
                if (ModList.get().isLoaded("computercraft")) {
                        modBus.addListener(ComputerPeripheral::register);
                }

                ModLoadingContext.get().getActiveContainer()
                                .registerConfig(ModConfig.Type.COMMON, Config.SPEC, "logistics-network/common.toml");
                ModLoadingContext.get().getActiveContainer()
                                .registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC,
                                                "logistics-network/client.toml");

                if (FMLEnvironment.dist == Dist.CLIENT) {
                        ConfigScreenRegistrar.register();
                }

                UpgradeLimitsConfig.load();
        }

        private void commonSetup(FMLCommonSetupEvent event) {
                event.enqueueWork(LinkedStorage::initialize);
        }

        @SubscribeEvent
        public static void onServerStarted(ServerStartedEvent event) {
                ThreadGuard.markServerThread();
                replaceAsyncRuntime();
        }

        @SubscribeEvent
        public static void onDatapackReload(AddReloadListenerEvent event) {
                replaceAsyncRuntime();
        }

        @SubscribeEvent
        public static void onServerStopping(ServerStoppingEvent event) {
                AsyncTransferRuntime.stop();
                LinkedStorage.stopCraftingRequests();
                ServerPayloadHandler.clearModifierKeys();
                TooltipLines.clear();
                ThreadGuard.clearServerThread();
        }

        private static void replaceAsyncRuntime() {
                if (Config.asyncPlanning) {
                        AsyncTransferRuntime.start();
                } else {
                        AsyncTransferRuntime.stop();
                }
        }

        private void registerPayloads(final RegisterPayloadHandlersEvent event) {
                final var registrar = event.registrar(MOD_ID).versioned("27");

                // Client -> Server
                registrar.playToServer(UpdateChannelPayload.TYPE, UpdateChannelPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleUpdateChannel);
                registrar.playToServer(AssignNetworkPayload.TYPE, AssignNetworkPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleAssignNetwork);
                registrar.playToServer(SetChannelFilterItemPayload.TYPE, SetChannelFilterItemPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetChannelFilterItem);
                registrar.playToServer(AddNodeFilterItemPayload.TYPE, AddNodeFilterItemPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleAddNodeFilterItem);
                registrar.playToServer(SetRecipeCardPayload.TYPE, SetRecipeCardPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetRecipeCard);
                registrar.playToServer(SelectNodeChannelPayload.TYPE, SelectNodeChannelPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSelectNodeChannel);
                registrar.playToServer(ModifyFilterModPayload.TYPE, ModifyFilterModPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleModifyFilterMod);
                registrar.playToServer(SetFilterEntryAmountPayload.TYPE, SetFilterEntryAmountPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetFilterEntryAmount);
                registrar.playToServer(SetFilterEntryEnchantedPayload.TYPE, SetFilterEntryEnchantedPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetFilterEntryEnchanted);
                registrar.playToServer(SetFilterEntrySlotMappingPayload.TYPE,
                                SetFilterEntrySlotMappingPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetFilterEntrySlotMapping);
                registrar.playToServer(SetFilterEntrySidePayload.TYPE, SetFilterEntrySidePayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetFilterEntrySide);
                registrar.playToServer(SetChannelNamePayload.TYPE, SetChannelNamePayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetChannelName);
                registrar.playToServer(OpenNodeFilterPayload.TYPE, OpenNodeFilterPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleOpenNodeFilter);
                registrar.playToServer(OpenNodeMenuPayload.TYPE, OpenNodeMenuPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleOpenNodeMenu);
                registrar.playToServer(SetFilterEntryTagPayload.TYPE, SetFilterEntryTagPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetFilterEntryTag);
                registrar.playToServer(SetFilterEntryNbtPayload.TYPE, SetFilterEntryNbtPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetFilterEntryNbt);
                registrar.playToServer(SetFilterEntryDurabilityPayload.TYPE,
                                SetFilterEntryDurabilityPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetFilterEntryDurability);
                registrar.playToServer(SetFilterFluidEntryPayload.TYPE, SetFilterFluidEntryPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetFilterFluidEntry);
                registrar.playToServer(SetFilterChemicalEntryPayload.TYPE, SetFilterChemicalEntryPayload.STREAM_CODEC,
                                (payload, context) -> ServerPayloadHandler.handleSetFilterChemicalEntry(payload,
                                                context));
                registrar.playToServer(SetFilterItemEntryPayload.TYPE, SetFilterItemEntryPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetFilterItemEntry);
                registrar.playToServer(SetNameFilterPayload.TYPE, SetNameFilterPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetNameFilter);
                registrar.playToServer(OpenFilterInSlotPayload.TYPE, OpenFilterInSlotPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleOpenFilterInSlot);
                registrar.playToServer(ScanAttachedStoragePayload.TYPE, ScanAttachedStoragePayload.STREAM_CODEC,
                                ServerPayloadHandler::handleScanAttachedStorage);
                registrar.playToServer(ToggleNodeVisibilityPayload.TYPE, ToggleNodeVisibilityPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleToggleVisibility);
                registrar.playToServer(SetDefaultNodeVisibilityPayload.TYPE,
                                SetDefaultNodeVisibilityPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetDefaultNodeVisibility);
                registrar.playToServer(SyncModifierKeysPayload.TYPE, SyncModifierKeysPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSyncModifierKeys);
                registrar.playToServer(CycleWrenchModePayload.TYPE, CycleWrenchModePayload.STREAM_CODEC,
                                ServerPayloadHandler::handleCycleWrenchMode);
                registrar.playToServer(SetWrenchModePayload.TYPE, SetWrenchModePayload.STREAM_CODEC,
                                SetWrenchModePayload::handle);
                registrar.playToServer(ToggleWornWrenchPayload.TYPE, ToggleWornWrenchPayload.STREAM_CODEC,
                                ToggleWornWrenchPayload::handle);
                registrar.playToServer(UseWornWrenchPayload.TYPE, UseWornWrenchPayload.STREAM_CODEC,
                                UseWornWrenchPayload::handle);
                registrar.playToServer(MoveGraphVerticesPayload.TYPE, MoveGraphVerticesPayload.STREAM_CODEC,
                                GraphPayloadHandler::handleMoveVertices);
                registrar.playToServer(SetNodeLabelsPayload.TYPE, SetNodeLabelsPayload.STREAM_CODEC,
                                GraphPayloadHandler::handleSetLabels);
                registrar.playToServer(PreviewGraphLabelsPayload.TYPE, PreviewGraphLabelsPayload.STREAM_CODEC,
                                GraphPayloadHandler::handlePreviewLabels);
                registrar.playToServer(ConfirmGraphLabelsPayload.TYPE, ConfirmGraphLabelsPayload.STREAM_CODEC,
                                GraphPayloadHandler::handleConfirmLabels);
                registrar.playToServer(MassSelectConnectedPayload.TYPE, MassSelectConnectedPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleMassSelectConnected);
                registrar.playToServer(CopyPasteConnectedPayload.TYPE, CopyPasteConnectedPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleCopyPasteConnected);
                registrar.playToServer(RenameNetworkPayload.TYPE, RenameNetworkPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleRenameNetwork);
                registrar.playToServer(DeleteNetworkPayload.TYPE, DeleteNetworkPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleDeleteNetwork);
                registrar.playToServer(SetNetworkColorPayload.TYPE, SetNetworkColorPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetNetworkColor);
                registrar.playToServer(SetWrenchColorsPayload.TYPE, SetWrenchColorsPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetWrenchColors);
                registrar.playToServer(SetWrenchFlowPayload.TYPE, SetWrenchFlowPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetWrenchFlow);
                registrar.playToServer(ApplyPatternPayload.TYPE, ApplyPatternPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleApplyPattern);
                registrar.playToServer(RequestNetworkNodesPayload.TYPE, RequestNetworkNodesPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleRequestNetworkNodes);
                registrar.playToServer(SetNodeLabelPayload.TYPE, SetNodeLabelPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetNodeLabel);
                registrar.playToServer(RequestNetworkLabelsPayload.TYPE, RequestNetworkLabelsPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleRequestNetworkLabels);
                registrar.playToServer(DeleteNetworkLabelPayload.TYPE, DeleteNetworkLabelPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleDeleteNetworkLabel);
                registrar.playToServer(SetNetworkNodesVisibilityPayload.TYPE,
                                SetNetworkNodesVisibilityPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetNetworkNodesVisibility);
                registrar.playToServer(ToggleNetworkNodeHighlightPayload.TYPE,
                                ToggleNetworkNodeHighlightPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleToggleNetworkNodeHighlight);
                registrar.playToServer(ToggleNetworkLabelHighlightPayload.TYPE,
                                ToggleNetworkLabelHighlightPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleToggleNetworkLabelHighlight);
                registrar.playToServer(RequestOpenNodeSettingsPayload.TYPE,
                                RequestOpenNodeSettingsPayload.STREAM_CODEC,
                                GraphPayloadHandler::handleOpenNodeSettings);
                registrar.playToServer(SubscribeTelemetryPayload.TYPE,
                                SubscribeTelemetryPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSubscribeTelemetry);
                registrar.playToServer(RequestChannelListPayload.TYPE,
                                RequestChannelListPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleRequestChannelList);
                registrar.playToServer(ToggleComputerPinnedNetworkPayload.TYPE,
                                ToggleComputerPinnedNetworkPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleToggleComputerPinnedNetwork);
                registrar.playToServer(ToggleNetworkFavoritePayload.TYPE,
                                ToggleNetworkFavoritePayload.STREAM_CODEC,
                                ServerPayloadHandler::handleToggleNetworkFavorite);
                registrar.playToServer(UpdateServerRackPayload.TYPE, UpdateServerRackPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleUpdateServerRack);
                registrar.playToServer(RequestNetworkExportPayload.TYPE,
                                RequestNetworkExportPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleRequestNetworkExport);
                registrar.playToServer(SetComputerWrenchClipboardPayload.TYPE,
                                SetComputerWrenchClipboardPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleSetComputerWrenchClipboard);
                registrar.playToServer(RequestStorageUpgradeCatalogPayload.TYPE,
                                RequestStorageUpgradeCatalogPayload.STREAM_CODEC,
                                ServerPayloadHandler::handleRequestStorageUpgradeCatalog);
                registrar.playToServer(InstallStorageUpgradePayload.TYPE,
                                InstallStorageUpgradePayload.STREAM_CODEC,
                                ServerPayloadHandler::handleInstallStorageUpgrade);
                registrar.playToServer(NetworkScanActionPayload.TYPE, NetworkScanActionPayload.STREAM_CODEC,
                                NetworkScanActionPayload::handle);

                registrar.playToServer(RequestOpenGraphPayload.TYPE, RequestOpenGraphPayload.STREAM_CODEC,
                                GraphPayloadHandler::handleOpen);
                registrar.playToServer(RequestNetworkGraphPayload.TYPE, RequestNetworkGraphPayload.STREAM_CODEC,
                                GraphPayloadHandler::handleRequest);
                registrar.playToServer(MoveGraphVertexPayload.TYPE, MoveGraphVertexPayload.STREAM_CODEC,
                                GraphPayloadHandler::handleMove);
                registrar.playToServer(ResetGraphLayoutPayload.TYPE, ResetGraphLayoutPayload.STREAM_CODEC,
                                GraphPayloadHandler::handleReset);
                registrar.playToServer(ReturnToComputerPayload.TYPE, ReturnToComputerPayload.STREAM_CODEC,
                                GraphPayloadHandler::handleReturn);
                registrar.playToClient(SyncNetworkGraphPayload.TYPE, SyncNetworkGraphPayload.STREAM_CODEC,
                                ClientPayloadHandler::handleSyncNetworkGraph);
                registrar.playToClient(GraphLabelPreviewPayload.TYPE, GraphLabelPreviewPayload.STREAM_CODEC,
                                ClientPayloadHandler::handleGraphLabelPreview);

                // Server -> Client
                registrar.playToClient(SyncMassPlacementChoicesPayload.TYPE,
                                SyncMassPlacementChoicesPayload.STREAM_CODEC,
                                ClientPayloadHandler::handleSyncMassPlacementChoices);
                registrar.playToClient(SyncMassPlacementRequirementsPayload.TYPE,
                                SyncMassPlacementRequirementsPayload.STREAM_CODEC,
                                ClientPayloadHandler::handleSyncMassPlacementRequirements);
                registrar.playToClient(SyncNetworkListPayload.TYPE, SyncNetworkListPayload.STREAM_CODEC,
                                ClientPayloadHandler::handleSyncNetworkList);
                registrar.playToClient(SyncNetworkNodesPayload.TYPE, SyncNetworkNodesPayload.STREAM_CODEC,
                                ClientPayloadHandler::handleSyncNetworkNodes);
                registrar.playToClient(SyncNetworkLabelsPayload.TYPE, SyncNetworkLabelsPayload.STREAM_CODEC,
                                ClientPayloadHandler::handleSyncNetworkLabels);
                registrar.playToClient(SyncChannelDataPayload.TYPE, SyncChannelDataPayload.STREAM_CODEC,
                                ClientPayloadHandler::handleSyncChannelData);
                registrar.playToClient(SyncFilterScanResultPayload.TYPE, SyncFilterScanResultPayload.STREAM_CODEC,
                                ClientPayloadHandler::handleSyncFilterScanResult);
                registrar.playToClient(SyncTelemetryPayload.TYPE, SyncTelemetryPayload.STREAM_CODEC,
                                ClientPayloadHandler::handleSyncTelemetry);
                registrar.playToClient(SyncChannelListPayload.TYPE, SyncChannelListPayload.STREAM_CODEC,
                                ClientPayloadHandler::handleSyncChannelList);
                registrar.playToClient(SyncServerRackPayload.TYPE, SyncServerRackPayload.STREAM_CODEC,
                                ClientPayloadHandler::handleSyncServerRack);
                registrar.playToClient(SyncNetworkExportPayload.TYPE, SyncNetworkExportPayload.STREAM_CODEC,
                                ClientPayloadHandler::handleSyncNetworkExport);
                registrar.playToClient(SyncStorageUpgradeCatalogPayload.TYPE,
                                SyncStorageUpgradeCatalogPayload.STREAM_CODEC,
                                ClientPayloadHandler::handleSyncStorageUpgradeCatalog);
                registrar.playToClient(SyncQueuedNodePlacementPayload.TYPE,
                                SyncQueuedNodePlacementPayload.STREAM_CODEC,
                                ClientPayloadHandler::handleSyncQueuedNodePlacement);
                registrar.playToClient(SyncNetworkScanPayload.TYPE, SyncNetworkScanPayload.STREAM_CODEC,
                                ClientPayloadHandler::handleSyncNetworkScan);
        }
}
