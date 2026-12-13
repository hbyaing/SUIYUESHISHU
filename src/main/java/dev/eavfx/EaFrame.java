package dev.eavfx;

import net.minecraft.world.phys.Vec3;

/** A world-space cast with a unit direction and an interpolated age in game ticks. */
public record EaFrame(long id, int ownerId, Vec3 origin, Vec3 direction,
                      float charge, float releaseAge, float strength,
                      float maxLength, long seed) {
    public static final int TRAVEL_TICKS=24;
    public boolean released() { return releaseAge >= 0; }
    public float blastAge() { return Math.max(0, releaseAge); }

    /** Shared accelerating wavefront: no terrain contact or damage ahead of the visible effect. */
    public static float lengthAt(float releaseAge, float maxLength) {
        if (releaseAge < 0 || releaseAge >= EaAudioConfig.RELEASE_SOUND_TICKS) return 0;
        float t=Math.min(1,releaseAge/TRAVEL_TICKS);
        return Math.min(maxLength,.75f+(maxLength-.75f)*t*(.08f+.92f*t));
    }

    public float length() { return lengthAt(releaseAge,maxLength); }

    public float fade() {
        if (!released()) return strength;
        float remaining = EaAudioConfig.RELEASE_SOUND_TICKS - releaseAge;
        return strength * Math.max(0, Math.min(1, remaining / 12f));
    }
}
