package dev.trainlights;

import com.simibubi.create.content.decoration.copycat.CopycatBlockEntity;
import dev.trainlights.client.LampManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Create copycat block entity (stores the housing material) plus the lamp's settings.
 */
public class TrainLampBlockEntity extends CopycatBlockEntity {
    private final LampSettings settings;
    private boolean chunkUnloading;
    /** Night-mode state last applied by the server; null = not applied yet. Only transitions switch the lamp. */
    private Boolean lastNight;

    public TrainLampBlockEntity(BlockPos pos, BlockState state) {
        this(TrainLights.LAMP_BE.get(), pos, state);
    }

    public TrainLampBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.settings = LampSettings.defaults(type(state));
    }

    private static LampType type(BlockState state) {
        return state.getBlock() instanceof TrainLampBlock b ? b.type : LampType.HEADLIGHT;
    }

    public LampSettings getSettings() {
        return settings;
    }

    /** Server side: apply new settings and sync them to clients. */
    public void applySettings(LampSettings newSettings) {
        newSettings.clamp();
        boolean nightWasOff = !settings.nightOnly;
        settings.set(newSettings);
        if (settings.nightOnly && nightWasOff) {
            lastNight = null; // apply immediately
        }
        setChanged();
        sendData();
    }

    /** Server: night mode switches the lamp at dusk/dawn. */
    public void serverTick() {
        if (level == null || !settings.nightOnly || level.getGameTime() % 20 != 0) {
            return;
        }
        boolean night = isDark(level);
        if (lastNight != null && lastNight == night) {
            return;
        }
        lastNight = night;
        BlockState state = getBlockState();
        if (state.hasProperty(TrainLampBlock.LIT) && state.getValue(TrainLampBlock.LIT) != night) {
            level.setBlock(worldPosition, state.setValue(TrainLampBlock.LIT, night), Block.UPDATE_ALL);
        }
    }

    /** Night, or dark enough from rain/thunder. */
    public static boolean isDark(net.minecraft.world.level.Level level) {
        return !level.dimensionType().hasFixedTime() && level.isNight();
    }

    public void clientTick() {
        if (level != null && level.isClientSide) {
            LampManager.trackStatic(worldPosition, getBlockState(), settings);
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.put("Settings", settings.save());
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("Settings")) {
            settings.set(LampSettings.load(tag.getCompound("Settings"), type(getBlockState())));
        }
    }

    @Override
    public void onChunkUnloaded() {
        chunkUnloading = true;
        super.onChunkUnloaded();
    }

    @Override
    public void invalidate() {
        super.invalidate();
        if (level != null && level.isClientSide) {
            LampManager.staticRemoved(worldPosition, chunkUnloading);
        }
    }
}
