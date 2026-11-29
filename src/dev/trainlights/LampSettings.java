package dev.trainlights;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;

/**
 * Per-lamp settings, stored in the block entity (and therefore carried along on Create contraptions and Sable ships).
 */
public final class LampSettings {
    public static final float MAX_RANGE = 512.0F;

    public int color;          // 0xRRGGBB
    public float brightness;   // 0.1 - 6
    public float range;        // blocks, 2 - 512
    public float cone;         // degrees, 2 - 85 (outer half-angle)
    public float softness;     // degrees, 0 - 40
    public float beam;         // visible light cone strength, 0 - 1
    public float beamLength;   // blocks, 0 - 128
    public float glow;         // lens glow size, 0 - 3
    public boolean farLighting = true; // light Distant Horizons terrain
    public boolean nightOnly;          // switch on at dusk, off at dawn

    /** Bumped on every change so the client knows when to re-upload a light. */
    public transient int version;

    public static LampSettings defaults(LampType t) {
        LampSettings s = new LampSettings();
        s.color = (Mth.floor(t.r * 255) << 16) | (Mth.floor(t.g * 255) << 8) | Mth.floor(t.b * 255);
        s.brightness = t.brightness;
        s.range = t.lightDistance;
        s.cone = t.coneDegrees;
        s.softness = t.softDegrees;
        s.beam = t.beamStrength;
        s.beamLength = t.beamLength;
        s.glow = t.glowSize;
        return s;
    }

    public float r() {
        return ((color >> 16) & 0xFF) / 255.0F;
    }

    public float g() {
        return ((color >> 8) & 0xFF) / 255.0F;
    }

    public float b() {
        return (color & 0xFF) / 255.0F;
    }

    public LampSettings copy() {
        LampSettings s = new LampSettings();
        s.set(this);
        return s;
    }

    public void set(LampSettings o) {
        color = o.color;
        brightness = o.brightness;
        range = o.range;
        cone = o.cone;
        softness = o.softness;
        beam = o.beam;
        beamLength = o.beamLength;
        glow = o.glow;
        farLighting = o.farLighting;
        nightOnly = o.nightOnly;
        version++;
    }

    public void clamp() {
        color &= 0xFFFFFF;
        brightness = Mth.clamp(brightness, 0.1F, 6.0F);
        range = Mth.clamp(range, 2.0F, MAX_RANGE);
        cone = Mth.clamp(cone, 2.0F, 85.0F);
        softness = Mth.clamp(softness, 0.0F, 40.0F);
        beam = Mth.clamp(beam, 0.0F, 1.0F);
        beamLength = Mth.clamp(beamLength, 0.0F, 128.0F);
        glow = Mth.clamp(glow, 0.0F, 3.0F);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Color", color);
        tag.putFloat("Brightness", brightness);
        tag.putFloat("Range", range);
        tag.putFloat("Cone", cone);
        tag.putFloat("Softness", softness);
        tag.putFloat("Beam", beam);
        tag.putFloat("BeamLength", beamLength);
        tag.putFloat("Glow", glow);
        tag.putBoolean("FarLighting", farLighting);
        tag.putBoolean("NightOnly", nightOnly);
        return tag;
    }

    /** Reads a settings tag; missing keys keep the lamp type's defaults. */
    public static LampSettings load(CompoundTag tag, LampType type) {
        LampSettings s = defaults(type);
        if (tag == null) {
            return s;
        }
        if (tag.contains("Color")) s.color = tag.getInt("Color");
        if (tag.contains("Brightness")) s.brightness = tag.getFloat("Brightness");
        if (tag.contains("Range")) s.range = tag.getFloat("Range");
        if (tag.contains("Cone")) s.cone = tag.getFloat("Cone");
        if (tag.contains("Softness")) s.softness = tag.getFloat("Softness");
        if (tag.contains("Beam")) s.beam = tag.getFloat("Beam");
        if (tag.contains("BeamLength")) s.beamLength = tag.getFloat("BeamLength");
        if (tag.contains("Glow")) s.glow = tag.getFloat("Glow");
        if (tag.contains("FarLighting")) s.farLighting = tag.getBoolean("FarLighting");
        if (tag.contains("NightOnly")) s.nightOnly = tag.getBoolean("NightOnly");
        s.clamp();
        return s;
    }
}
