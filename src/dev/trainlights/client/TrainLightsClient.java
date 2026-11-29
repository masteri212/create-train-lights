package dev.trainlights.client;

import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

public final class TrainLightsClient {
    private TrainLightsClient() {
    }

    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(TrainLightsClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(TrainLightsClient::onRenderStage);
        NeoForge.EVENT_BUS.addListener(TrainLightsClient::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(TrainLightsClient::onLogout);
        modBus.addListener(TrainLightsClient::wrapModels);
        modBus.addListener(TrainLightsClient::blockColors);
        modBus.addListener((net.neoforged.fml.event.lifecycle.FMLClientSetupEvent e) -> {
            if (LampManager.DISTANT_HORIZONS) {
                e.enqueueWork(dev.trainlights.compat.DhFarLighting::register);
            }
        });
    }

    /** Swap every lamp blockstate model for the copycat-aware wrapper. */
    private static void wrapModels(net.neoforged.neoforge.client.event.ModelEvent.ModifyBakingResult event) {
        var models = event.getModels();
        for (var holder : dev.trainlights.TrainLights.LAMPS) {
            for (var state : holder.get().getStateDefinition().getPossibleStates()) {
                var key = net.minecraft.client.renderer.block.BlockModelShaper.stateToModelLocation(state);
                var model = models.get(key);
                if (model != null && !(model instanceof LampCopycatModel)) {
                    models.put(key, new LampCopycatModel(model));
                }
            }
        }
    }

    /** Copycat materials keep their tint (grass, leaves...). */
    private static void blockColors(net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.Block event) {
        event.register(com.simibubi.create.content.decoration.copycat.CopycatBlock.wrappedColor(),
                dev.trainlights.TrainLights.LAMPS.stream().map(h -> (net.minecraft.world.level.block.Block) h.get())
                        .toArray(net.minecraft.world.level.block.Block[]::new));
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        LampManager.clientTick(mc.level);
    }

    private static void onRenderStage(RenderLevelStageEvent event) {
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            // Place lamps (moving ones follow their train / ship) before anything uses them this frame.
            LampManager.updateFrame(event.getCamera(), partialTick);
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            NearLighting.render(event.getCamera(), event.getModelViewMatrix(), event.getProjectionMatrix());
            LampRenderer.render(event.getPoseStack(), event.getCamera(), partialTick);
        }
    }

    private static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            LampManager.clearAll();
        }
    }

    private static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        LampManager.clearAll();
    }
}
