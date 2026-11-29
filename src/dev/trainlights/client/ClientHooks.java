package dev.trainlights.client;

import dev.trainlights.TrainLampBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/** Client-only entry points called from common code behind an isClientSide check. */
public final class ClientHooks {
    private ClientHooks() {
    }

    public static void openLampScreen(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof TrainLampBlockEntity be) {
            mc.setScreen(new LampSettingsScreen(be));
        }
    }
}
