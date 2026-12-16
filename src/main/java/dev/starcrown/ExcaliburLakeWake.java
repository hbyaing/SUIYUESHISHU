package dev.starcrown;

import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Tick-sampled footfalls. Each crest stays at the original contact, even through a blink. */
final class ExcaliburLakeWake {
    private static final int LIFE = 19, MAX_DROPS = 48;
    private static final Map<Player, Track> TRACKS = new IdentityHashMap<>();
    private static final ArrayDeque<Drop> DROPS = new ArrayDeque<>();
    private static int clock;

    private static final class Track {
        int foot, last;
        Vec3 point;
    }
    private record Patch(int x, int z) {}
    private record Drop(Vec3 center, int born, double power, float turn, Patch[] tiles) {}

    static void clear() { TRACKS.clear(); DROPS.clear(); clock = 0; }
    static boolean active() { return !DROPS.isEmpty(); }

    static void tick(ClientLevel level, Player observer) {
        if (observer == null) { clear(); return; }
        clock++;
        while (!DROPS.isEmpty() && clock - DROPS.peekFirst().born >= LIFE) DROPS.removeFirst();
        TRACKS.keySet().removeIf(p -> p.isRemoved() || p.level() != level || p.distanceToSqr(observer) > 32*32);
        for (var player : level.players()) {
            if (!player.onGround() || player.distanceToSqr(observer) > 32*32 || player.isInvisibleTo(observer)
                    || !ExcaliburLake.supported(player)) {
                TRACKS.remove(player);
                continue;
            }
            var track = TRACKS.computeIfAbsent(player, unused -> new Track());
            Vec3 here = player.position();
            boolean landing = track.point == null || track.point.distanceToSqr(here) > 4;
            boolean moving = !landing && track.point.distanceToSqr(here) > .0009;
            int foot = StudioClips.plantedFoot(player);
            boolean stride = moving && foot != track.foot && clock - track.last >= 2;
            track.foot = foot;
            track.point = here;
            if (!landing && !stride && clock - track.last < (moving ? 10 : 26)) continue;
            track.last = clock;
            if (ExcaliburChant.activeHand(player) != null) continue;
            double power = landing ? 1 : moving ? (player.isSprinting() ? .89 : .67) : .31;
            float yaw = player.yBodyRot * Mth.DEG_TO_RAD;
            double side = moving ? -.135 * foot : 0, lead = moving ? .15 : 0;
            Vec3 contact = here.add(side * Math.cos(yaw) - lead * Math.sin(yaw), 0,
                    side * Math.sin(yaw) + lead * Math.cos(yaw));
            emit(level, contact, power, yaw + (foot < 0 ? .28f : -.28f));
            if (power > .4 && !player.isSilent() && player.distanceToSqr(observer) < 16*16) {
                level.playLocalSound(contact.x, contact.y, contact.z,
                        landing ? SoundEvents.PLAYER_SPLASH : SoundEvents.PLAYER_SWIM, SoundSource.PLAYERS,
                        (float)(power * (landing ? .23 : .16)), 1.34f + foot * .08f, false);
            }
        }
    }

    private static void emit(ClientLevel level, Vec3 p, double power, float turn) {
        // Sample the water plane at impact. Clip the expanding crest at dry shoreline tiles.
        var pos = new BlockPos.MutableBlockPos();
        var tiles = new java.util.ArrayList<Patch>(12);
        double radius = .75 + .76 * power;
        for (int x = Mth.floor(p.x-radius); x <= Mth.floor(p.x+radius); x++) {
            for (int z = Mth.floor(p.z-radius); z <= Mth.floor(p.z+radius); z++) {
                pos.set(x, Mth.floor(p.y), z);
                if (level.hasChunkAt(pos) && Math.abs(ExcaliburLake.surface(level, pos, level.getBlockState(pos)) - p.y) < .002)
                    tiles.add(new Patch(x,z));
            }
        }
        if (tiles.isEmpty()) return;
        if (DROPS.size() == MAX_DROPS) DROPS.removeFirst();
        DROPS.addLast(new Drop(p, clock, power, turn, tiles.toArray(Patch[]::new)));
    }

    static void draw(ExcaliburVisuals.Frame f, float partial) {
        for (var drop : DROPS) {
            if (drop.center.distanceToSqr(f.camera) > 36*36 || f.camera.y <= drop.center.y) continue;
            float age = (clock - drop.born + partial) / LIFE;
            int time = Mth.clamp(Math.round(age * 65535), 0, 65535);
            int direction = Math.round(drop.turn * (255 / (2*Mth.PI))) & 255;
            for (var tile : drop.tiles) {
                int x = tile.x, z = tile.z;
                vertex(f,drop,x,z,time,direction); vertex(f,drop,x,z+1,time,direction);
                vertex(f,drop,x+1,z+1,time,direction); vertex(f,drop,x+1,z,time,direction);
            }
        }
    }

    static void spray(ExcaliburVisuals.Frame f, float partial) {
        for (var drop : DROPS) {
            double elapsed = clock - drop.born + partial;
            if (drop.power < .4 || elapsed >= 9 || drop.center.distanceToSqr(f.camera) > 24*24
                    || f.camera.y <= drop.center.y) continue;
            // A short fan of droplets leaves the real footprint and returns to the same water plane.
            int count = drop.power == 1 ? 15 : 9;
            for (int i = 0; i < count; i++) {
                double life = 4.4 + (i * 13 % 11) * .38;
                double t = elapsed / life;
                if (t >= 1) continue;
                double angle = drop.turn + (drop.power == 1 ? i * 2.4 : (i * 7 % 9 - 4) * .37);
                double reach = .12 + (.17 + .026 * (i * 7 % 11)) * drop.power * t;
                double lift = (.12 + .031 * (i * 3 % 7)) * drop.power;
                double fade = Math.sin(Math.PI*t);
                Vec3 point = drop.center.add(Math.sin(angle) * reach, .024 + lift*4*t*(1-t), -Math.cos(angle)*reach);
                double size = (.041 + .013 * (i % 4)) * (.53 + .47 * fade);
                f.sprite(ExcaliburVisuals.GLOW, point, size, 0, 0xb8fffb, .72 * fade);
                if (i%3 == 0) f.sprite(ExcaliburVisuals.GLINT, point, size*1.74, angle+t, 0xedfff8, .91*fade);
            }
        }
    }

    private static void vertex(ExcaliburVisuals.Frame f, Drop drop, int x, int z, int time, int direction) {
        var p = drop.center;
        f.out.vertex(f.pose, (float)(x - f.camera.x), (float)(p.y + .012 - f.camera.y), (float)(z - f.camera.z))
                .color(time >> 8, time & 255, direction, (int)(drop.power * 255))
                .uv((float)(x - p.x), (float)(z - p.z)).overlayCoords(0, 0)
                .uv2(0, 1).normal(0, 1, 0).endVertex();
    }
}
