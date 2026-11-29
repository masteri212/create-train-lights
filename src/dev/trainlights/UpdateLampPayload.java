package dev.trainlights;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client -> server: new settings for the lamp at {@code pos}.
 */
public record UpdateLampPayload(BlockPos pos, CompoundTag settings) implements CustomPacketPayload {
    public static final Type<UpdateLampPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(TrainLights.MODID, "update_lamp"));
    public static final StreamCodec<RegistryFriendlyByteBuf, UpdateLampPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, UpdateLampPayload::pos,
            ByteBufCodecs.COMPOUND_TAG, UpdateLampPayload::settings,
            UpdateLampPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(UpdateLampPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) {
                return;
            }
            BlockPos pos = payload.pos();
            if (!player.level().isLoaded(pos)
                    || dev.trainlights.compat.SableCompat.distanceSq(player.level(), player.position(), pos.getCenter()) > 64 * 64) {
                return;
            }
            BlockEntity be = player.level().getBlockEntity(pos);
            if (be instanceof TrainLampBlockEntity lamp && be.getBlockState().getBlock() instanceof TrainLampBlock block) {
                lamp.applySettings(LampSettings.load(payload.settings(), block.type));
            }
        });
    }
}
