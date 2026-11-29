package dev.trainlights;

/**
 * Look of each lamp. Angles in degrees, distances in blocks.
 */
public enum LampType {
    //            r      g      b     range    bright cone soft  beamLen beamStr glow  blockLight
    HEADLIGHT   (1.00F, 0.93F, 0.78F, 56.0F,  2.4F, 16F,  6F,  28.0F,  0.30F, 0.75F, 12),
    TAIL_LIGHT  (1.00F, 0.08F, 0.05F,  7.0F,  1.3F, 55F, 25F,   2.5F,  0.18F, 0.45F, 7),
    MARKER_LIGHT(1.00F, 0.55F, 0.08F,  6.0F,  1.1F, 60F, 25F,   0.0F,  0.00F, 0.40F, 7);

    public final float r, g, b;
    public final float lightDistance;
    public final float brightness;
    public final float coneDegrees;
    public final float softDegrees;
    public final float beamLength;
    public final float beamStrength;
    public final float glowSize;
    public final int blockLight;

    LampType(float r, float g, float b, float lightDistance, float brightness, float coneDegrees, float softDegrees,
             float beamLength, float beamStrength, float glowSize, int blockLight) {
        this.r = r;
        this.g = g;
        this.b = b;
        this.lightDistance = lightDistance;
        this.brightness = brightness;
        this.coneDegrees = coneDegrees;
        this.softDegrees = softDegrees;
        this.beamLength = beamLength;
        this.beamStrength = beamStrength;
        this.glowSize = glowSize;
        this.blockLight = blockLight;
    }
}
