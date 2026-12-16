package me.almana.logisticsnetworks;

import me.almana.logisticsnetworks.network.*;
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
                final var registrar = event.registrar(MOD_ID).versioned("24");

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
        }
}
