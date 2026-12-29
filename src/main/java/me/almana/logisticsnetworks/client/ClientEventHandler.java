package me.almana.logisticsnetworks.client;

import com.mojang.logging.LogUtils;
import me.almana.logisticsnetworks.Config;
import me.almana.logisticsnetworks.LogisticsNetworks;
import me.almana.logisticsnetworks.client.model.NodeModel;
import me.almana.logisticsnetworks.client.screen.ClipboardScreen;
import me.almana.logisticsnetworks.client.screen.ComputerScreen;
import me.almana.logisticsnetworks.client.screen.FilterScreen;
import me.almana.logisticsnetworks.client.screen.MassPlacementScreen;
import me.almana.logisticsnetworks.client.screen.NodeScreen;
import me.almana.logisticsnetworks.client.screen.NodeGraphScreen;
import me.almana.logisticsnetworks.client.screen.PatternSetterScreen;
import me.almana.logisticsnetworks.client.screen.RecipeCardScreen;
import me.almana.logisticsnetworks.client.screen.ServerRackScreen;
import me.almana.logisticsnetworks.client.theme.ThemeState;
import me.almana.logisticsnetworks.client.tooltip.ClientFilterPreviewTooltip;
import me.almana.logisticsnetworks.client.tooltip.FilterPreviewTooltip;
import me.almana.logisticsnetworks.registration.Registration;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = LogisticsNetworks.MOD_ID, value = Dist.CLIENT)
public class ClientEventHandler {

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Registration.LOGISTICS_NODE.get(), LogisticsNodeRenderer::new);
    }

    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(Registration.NODE_MENU.get(), NodeScreen::new);
        event.register(Registration.SERVER_RACK_MENU.get(), ServerRackScreen::new);
        event.register(Registration.NODE_GRAPH_MENU.get(), NodeGraphScreen::new);
        event.register(Registration.FILTER_MENU.get(), FilterScreen::new);
        event.register(Registration.CLIPBOARD_MENU.get(), ClipboardScreen::new);
        event.register(Registration.MASS_PLACEMENT_MENU.get(), MassPlacementScreen::new);
        event.register(Registration.PATTERN_SETTER_MENU.get(), PatternSetterScreen::new);
        event.register(Registration.COMPUTER_MENU.get(), ComputerScreen::new);
        event.register(Registration.RECIPE_CARD_MENU.get(), RecipeCardScreen::new);
    }

    @SubscribeEvent
    public static void registerTooltips(RegisterClientTooltipComponentFactoriesEvent event) {
        event.register(FilterPreviewTooltip.class, ClientFilterPreviewTooltip::new);
    }

    @SubscribeEvent
    public static void addPacks(AddPackFindersEvent event) {
        event.addPackFinders(
                ResourceLocation.fromNamespaceAndPath(LogisticsNetworks.MOD_ID, "resourcepacks/original_textures"),
                PackType.CLIENT_RESOURCES,
                Component.translatable("pack.logisticsnetworks.original_textures"),
                PackSource.BUILT_IN, false, Pack.Position.TOP);
    }

    @SubscribeEvent
    public static void registerLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(NodeModel.LAYER_LOCATION, NodeModel::createBodyLayer);
    }

    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ThemeState.load();
            DefaultNodeVisibilitySync.send();
            reserveGraphCanvas();
        });
    }

    private static void reserveGraphCanvas() {
        if (!ModList.get().isLoaded("ftblibrary")) return;
        try {
            Class<?> api = Class.forName("dev.ftb.mods.ftblibrary.api.client.FTBLibraryClientApi");
            api.getMethod("addSidebarScreenBlacklist", String[].class).invoke(api.getMethod("get").invoke(null),
                    (Object) new String[]{NodeGraphScreen.class.getName()});
        } catch (ReflectiveOperationException exception) {
            if (Config.debugMode) {
                LogUtils.getLogger().debug("Unable to reserve graph canvas from FTB sidebar", exception);
            }
        }
    }

    @SubscribeEvent
    public static void clientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        NodeGraphScreen.clearSession();
    }

    @SubscribeEvent
    public static void clientLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) LogisticsNodeRenderer.clearLevelCache();
    }

    @SubscribeEvent
    public static void clientLogin(ClientPlayerNetworkEvent.LoggingIn event) {
        DefaultNodeVisibilitySync.send();
    }
}
