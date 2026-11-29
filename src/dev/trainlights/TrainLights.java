package dev.trainlights;

import dev.trainlights.client.TrainLightsClient;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.world.item.BlockItem;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

@Mod(TrainLights.MODID)
public final class TrainLights {
    public static final String MODID = "trainlights";

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MODID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    /** All lamp blocks, in creative-tab order (style, then type). */
    public static final List<DeferredBlock<TrainLampBlock>> LAMPS = new ArrayList<>();
    public static final List<DeferredItem<BlockItem>> LAMP_ITEMS = new ArrayList<>();

    static {
        for (LampStyle style : LampStyle.values()) {
            String prefix = switch (style) {
                case MODERN -> "train";
                case LANTERN -> "lantern";
                case FLAT -> "flat";
            };
            for (LampType type : LampType.values()) {
                String suffix = switch (type) {
                    case HEADLIGHT -> "headlight";
                    case TAIL_LIGHT -> "tail_light";
                    case MARKER_LIGHT -> "marker_light";
                };
                DeferredBlock<TrainLampBlock> block = lamp(prefix + "_" + suffix, type, style);
                LAMPS.add(block);
                LAMP_ITEMS.add(ITEMS.registerSimpleBlockItem(block));
            }
        }
    }

    @SuppressWarnings("DataFlowIssue")
    public static final Supplier<BlockEntityType<TrainLampBlockEntity>> LAMP_BE = BLOCK_ENTITIES.register("train_lamp",
            () -> BlockEntityType.Builder.of(TrainLampBlockEntity::new,
                    LAMPS.stream().map(DeferredBlock::get).toArray(TrainLampBlock[]::new)).build(null));

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.trainlights"))
            .icon(() -> new ItemStack(LAMP_ITEMS.get(0).get()))
            .displayItems((params, out) -> LAMP_ITEMS.forEach(i -> out.accept(i.get())))
            .build());

    private static DeferredBlock<TrainLampBlock> lamp(String name, LampType type, LampStyle style) {
        return BLOCKS.register(name, () -> new TrainLampBlock(type, style, BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL)
                .strength(1.5F, 6.0F)
                .sound(SoundType.LANTERN)
                .noOcclusion()
                .lightLevel(state -> state.getValue(TrainLampBlock.LIT) ? type.blockLight : 0)));
    }

    private static void registerPayloads(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(UpdateLampPayload.TYPE, UpdateLampPayload.CODEC, UpdateLampPayload::handle);
    }

    public TrainLights(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        TABS.register(modBus);
        modBus.addListener(TrainLights::registerPayloads);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            TrainLightsClient.init(modBus);
        }
    }
}
