package dev.trainlights.client;

import com.mojang.math.Transformation;
import com.simibubi.create.content.decoration.copycat.CopycatModel;
import dev.trainlights.LampStyle;
import dev.trainlights.TrainLampBlock;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Copycat lamp model. With a material applied, every housing box face is re-baked with the material's texture for
 * that (world) direction; the lens comes from the lamp's own model. An empty lamp's material is Create's copycat
 * base, so it looks like any other empty copycat.
 */
public class LampCopycatModel extends CopycatModel {
    private static final FaceBakery BAKERY = new FaceBakery();
    private record Key(BlockState state, BlockState material, RenderType renderType) {
    }

    private final Map<Key, List<BakedQuad>> cache = new ConcurrentHashMap<>();

    public LampCopycatModel(BakedModel original) {
        super(original);
    }

    @Override
    protected List<BakedQuad> getCroppedQuads(BlockState state, Direction side, RandomSource rand, BlockState material,
                                              ModelData wrappedData, RenderType renderType) {
        if (material == null || !(state.getBlock() instanceof TrainLampBlock block)) {
            return originalModel.getQuads(state, side, rand, wrappedData, renderType);
        }

        List<BakedQuad> out = new ArrayList<>();
        // Lens quads from the lamp's own model (keeps the lit/unlit lens and its glow).
        for (BakedQuad q : originalModel.getQuads(state, side, rand, wrappedData, renderType)) {
            if (isLens(q)) {
                out.add(q);
            }
        }
        if (side == null) {
            out.addAll(cache.computeIfAbsent(new Key(state, material, renderType),
                    k -> bakeHousing(block.style, state, material, rand, renderType)));
        }
        return out;
    }

    private static boolean isLens(BakedQuad q) {
        return q.getSprite().contents().name().getPath().contains("lens_");
    }

    private static List<BakedQuad> bakeHousing(LampStyle style, BlockState state, BlockState material, RandomSource rand,
                                               RenderType renderType) {
        Direction facing = state.getValue(TrainLampBlock.FACING);
        int[] rot = LampStyle.modelRotation(facing);
        BlockModelRotation rotation = BlockModelRotation.by(rot[0], rot[1]);
        ModelState uvLocked = new ModelState() {
            @Override
            public Transformation getRotation() {
                return rotation.getRotation();
            }

            @Override
            public boolean isUvLocked() {
                return true;
            }
        };

        BakedModel materialModel = getModelOf(material);
        List<BakedQuad> out = new ArrayList<>();
        for (float[] b : style.boxes) {
            Vector3f from = new Vector3f(b[0], b[1], b[2]);
            Vector3f to = new Vector3f(b[3], b[4], b[5]);
            for (Direction face : Direction.values()) {
                Direction worldFace = Direction.rotate(rotation.getRotation().getMatrix(), face);
                Source src = source(materialModel, material, worldFace, rand, renderType);
                BlockElementFace elementFace = new BlockElementFace(null, src.tint, "#housing",
                        new BlockFaceUV(defaultUv(face, from, to), 0));
                out.add(BAKERY.bakeQuad(from, to, elementFace, src.sprite, face, uvLocked, null, true));
            }
        }
        return out;
    }

    private record Source(TextureAtlasSprite sprite, int tint) {
    }

    /** Texture and tint the material uses on a given world-facing side. */
    private static Source source(BakedModel model, BlockState material, Direction worldFace, RandomSource rand, RenderType rt) {
        List<BakedQuad> quads = model.getQuads(material, worldFace, rand, ModelData.EMPTY, rt);
        if (quads.isEmpty()) {
            for (BakedQuad q : model.getQuads(material, null, rand, ModelData.EMPTY, rt)) {
                if (q.getDirection() == worldFace) {
                    return new Source(q.getSprite(), q.getTintIndex());
                }
            }
            return new Source(model.getParticleIcon(ModelData.EMPTY), -1);
        }
        BakedQuad q = quads.get(0);
        return new Source(q.getSprite(), q.getTintIndex());
    }

    /** Vanilla's default UVs for an element face (what a JSON model gets when "uv" is omitted). */
    private static float[] defaultUv(Direction face, Vector3f from, Vector3f to) {
        return switch (face) {
            case DOWN -> new float[]{from.x, 16 - to.z, to.x, 16 - from.z};
            case UP -> new float[]{from.x, from.z, to.x, to.z};
            case NORTH -> new float[]{16 - to.x, 16 - to.y, 16 - from.x, 16 - from.y};
            case SOUTH -> new float[]{from.x, 16 - to.y, to.x, 16 - from.y};
            case WEST -> new float[]{from.z, 16 - to.y, to.z, 16 - from.y};
            case EAST -> new float[]{16 - to.z, 16 - to.y, 16 - from.z, 16 - from.y};
        };
    }
}
