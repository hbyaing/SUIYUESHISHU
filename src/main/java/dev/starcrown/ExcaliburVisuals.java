package dev.starcrown;

import net.minecraft.world.entity.player.Player;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

@Mod.EventBusSubscriber(modid = StarcrownDoll.ID, value = Dist.CLIENT)
public final class ExcaliburVisuals {
    private static final int BAND = 0, STAR = 3, SCRATCH = 8, SIGIL = 9;
    static final int GLOW = 4, GLINT = 10;
    private static final int GOLD = 0xffb431, IVORY = 0xfff6cb, AMBER = 0xf8851d,
            MINT = 0xc6ffe0;
    private static final double TAU = Math.PI * 2;
    private static final ResourceLocation ATLAS = new ResourceLocation(StarcrownDoll.ID, "textures/effect/excalibur.png");
    private static final RenderType MATERIAL = RenderType.entityTranslucentEmissive(ATLAS);
    // Native entity translucency keeps the active pack's G-buffer, depth and blend policy.
    private static final RenderType PACK_MATERIAL = RenderType.entityTranslucent(ATLAS, false);
    private static final RenderType WORLD_LIGHT = ExcaliburWorldLight.material(ATLAS);
    static final RenderType GROUND_RIPPLES = ExcaliburWorldLight.ripples(ATLAS);
    private static final MultiBufferSource.BufferSource BUFFERS =
            MultiBufferSource.immediate(new BufferBuilder(32768));
    private static final Deque<Active> ACTIVE = new ArrayDeque<>();
    private static ClientLevel world;

    // A server time correction may skip or repeat several ticks on a busy
    // client. Keep the short beam, sound and camera on one pause-aware clock.
    private static long beamTicks;
    static long beamClock() { return beamTicks; }

    // Client-local cues use the existing arc packet. No extra sound packet
    // or registry entry is needed. The impact at a target stays independent.
    private static final net.minecraft.sounds.SoundEvent SWING = swingSound("excalibur_swing");
    private static final net.minecraft.sounds.SoundEvent RETURN = swingSound("excalibur_return");

    private static net.minecraft.sounds.SoundEvent swingSound(String path) {
        return net.minecraft.sounds.SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath(StarcrownDoll.ID, path));
    }

    static final class Active {
        private final ExcaliburEffects.Effect cue;
        private final long born;
        private boolean sounded;
        private final long contactAt;
        private final ExcaliburWindBlast wave;
        private final ExcaliburMana.Path crescent;
        private final ExcaliburWave.Surface ground;
        private final int veilSlot;

        private static boolean local(ExcaliburEffects.Kind kind) {
            return switch (kind) {
                case BEAM, WIND, WIND_HIT, VEIL, REVEAL, DASH, AIR_CUT, GOLD_CUT, PARRY, BLINK, SUNWAVE -> true;
                default -> false;
            };
        }

        // Ordinary swings still carry their contact sound and hit timing. Only
        // a successfully emitted mana crescent has geometry in the air pass.
        boolean drawsAir() {
            return switch (cue.kind()) {
                case AIR_CUT, GOLD_CUT -> crescent!=null;
                case BEAM -> false;
                default -> local(cue.kind());
            };
        }

        Active(ExcaliburEffects.Effect cue, long born) {
            this.cue = cue;
            // An empowered cut shares its contact time with the upper-body action.
            this.born = local(cue.kind()) ? beamTicks + ExcaliburMotion.localCutDelay(cue) : born;
            crescent = ExcaliburMana.emit(world,cue,this.born);
            contactAt = contactTick(cue);
            veilSlot = cue.kind() == ExcaliburEffects.Kind.VEIL && world.getEntity(cue.owner()) instanceof Player player
                    ? player.getInventory().selected : -1;
            this.wave = cue.kind() == ExcaliburEffects.Kind.WIND ? new ExcaliburWindBlast(cue,world) : null;
            ground=cue.kind()==ExcaliburEffects.Kind.SUNWAVE
                    ? new ExcaliburWave.Surface(world,cue.start(),cue.end().subtract(cue.start()),cue.waveTier()):null;
        }

        // The server sends the arc before the direct hit. Match only a still
        // pending arc from this player. A hit without one gets instant feedback.
        private static long contactTick(ExcaliburEffects.Effect hit) {
            if (hit.strength()!=1 || (hit.kind()!=ExcaliburEffects.Kind.HIT &&
                    hit.kind()!=ExcaliburEffects.Kind.WIND_HIT)) return Long.MIN_VALUE;
            for (var it=ACTIVE.descendingIterator();it.hasNext();) {
                var arc=it.next();
                if (arc.cue.owner()==hit.owner() && (arc.cue.kind()==ExcaliburEffects.Kind.GOLD_CUT ||
                        arc.cue.kind()==ExcaliburEffects.Kind.AIR_CUT)) return Math.max(beamTicks,arc.born);
            }
            return beamTicks;
        }

        boolean sameGrip(Player player, int hand) {
            return hand == 2 || player.getInventory().selected == veilSlot;
        }
        ExcaliburEffects.Effect cue() { return cue; }
        long born() { return born; }
        long age(long worldTick) {
            return (local(cue.kind()) ? beamTicks : worldTick) - born;
        }

        // The samples crest about 120 ms after onset. Start the air at most
        // two ticks early, even when a late packet shortens the hand delay.
        void soundAtCut(ClientLevel level, long now) {
            if (sounded) return;
            boolean hit = contactAt!=Long.MIN_VALUE;
            if (hit) {
                if (now < contactAt) return;
            } else if ((cue.kind()!=ExcaliburEffects.Kind.AIR_CUT &&
                    cue.kind()!=ExcaliburEffects.Kind.GOLD_CUT) || now < born-2) return;
            sounded = true;
            if (now >= (hit ? contactAt : born) + cue.kind().ticks) return;
            var owner = level.getEntity(cue.owner());
            boolean back = owner instanceof Player player && ExcaliburMotion.returning(player);
            Vec3 pos = cue.start();
            if (!hit && owner != null && owner == Minecraft.getInstance().player) pos=owner.getEyePosition();
            var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
            if (camera.isInitialized() && camera.getPosition().distanceToSqr(pos)>16*16) return;
            boolean strong = cue.strength()>1;
            float pitch = (strong ? .91f : .98f) + level.random.nextFloat()*.04f;
            var sound = hit ? ExcaliburEffects.Cue.SLASH.sound.get() : back ? RETURN : SWING;
            float volume = hit ? .49f : strong ? .72f : .52f;
            level.playLocalSound(pos.x,pos.y,pos.z,sound,SoundSource.PLAYERS,volume,pitch,false);
        }

        // The flash and its single, stationary sound use the same local beam clock.
        // Each observer already has the server-clipped end point. No second packet,
        // terrain change, camera offset or speed-of-sound delay can shift the cue.
        void soundAtFlash(ClientLevel level, long now) {
            if (sounded || cue.kind() != ExcaliburEffects.Kind.BEAM || now - born < HIT_CROWN_START) return;
            sounded = true;
            if (now - born >= RELEASE_VISUAL_TICKS) return;
            Vec3 p = cue.end();
            var listener = Minecraft.getInstance().gameRenderer.getMainCamera();
            double range = ExcaliburEffects.IMPACT_SHAKE_RANGE;
            if (listener.isInitialized() && listener.getPosition().distanceToSqr(p) > range * range) return;
            level.playLocalSound(p.x, p.y, p.z, ExcaliburEffects.Cue.SOLID_IMPACT.sound.get(),
                    SoundSource.PLAYERS, 1.85f, 1.0f, false);
        }
    }

    @SubscribeEvent
    public static void impacts(TickEvent.ClientTickEvent event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        if (event.phase == TickEvent.Phase.START) {
            beamTicks++;
            return;
        }
        bindWorld(mc.level);
        ExcaliburLakeWake.tick(mc.level, mc.player);
        for (Active active : ACTIVE) {
            active.soundAtCut(mc.level, beamTicks);
            active.soundAtFlash(mc.level, beamTicks);
        }
    }

    static Iterable<Active> activeEffects(){return ACTIVE;}

    static void receive(ExcaliburEffects.Effect cue) {
        var level = Minecraft.getInstance().level;
        bindWorld(level);
        if (level == null || !level.dimension().location().equals(cue.dimension())) return;
        ExcaliburReleaseCamera.beam(cue);
        if (ACTIVE.size() >= 64) ACTIVE.removeFirst();
        ACTIVE.addLast(new Active(cue, level.getGameTime()));
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() == world) bindWorld(null);
    }

    private static void bindWorld(ClientLevel level) {
        if (world != level) {
            ACTIVE.clear();
            ExcaliburGroundSparks.clear();
            ExcaliburLakeWake.clear();
            SKY_FEET.clear();
            ExcaliburRadiance.clear();
            ExcaliburWindBlade.reset();
            world = level;
        }
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES
                && event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        boolean pack = ShaderPackCompat.active();
        if (event.getStage() != (pack ? RenderLevelStageEvent.Stage.AFTER_ENTITIES
                : RenderLevelStageEvent.Stage.AFTER_PARTICLES) || ShaderPackCompat.shadowPass()) return;
        var level = Minecraft.getInstance().level;
        bindWorld(level);
        if (level == null) return;
        long tick = level.getGameTime();
        float partial = event.getPartialTick();
        ACTIVE.removeIf(a -> (a.sounded || a.contactAt==Long.MIN_VALUE) && a.age(tick) >= (a.cue.kind() == ExcaliburEffects.Kind.BEAM
                ? RELEASE_VISUAL_TICKS : a.cue.kind().ticks));
        Frame f = pack ? null : ExcaliburGroundSparks.draw(event, level, partial);
        for (var active : ACTIVE) {
            if (Active.local(active.cue.kind()) || active.age(tick)>=active.cue.kind().ticks) continue;
            if (f == null) f = new Frame(event, false);
            draw(f, level, active, active.age(tick) + partial, partial);
        }
        if (!pack && f != null) BUFFERS.endBatch(MATERIAL);
        if (!pack) drawRipples(event, partial);
        // The dawn pass resolves the sky before the luminous meshes, including with Oculus.
        // Only non-beam item effects use the native pack entity stream.
        // Do not endBatch, clear a particles target, or bind Minecraft's main framebuffer here.
    }

    private static void drawRipples(RenderLevelStageEvent event, float partial) {
        boolean any = ExcaliburGroundSparks.drawRipples(event, partial);
        if (ExcaliburLakeWake.active()) {
            ExcaliburLakeWake.draw(new Frame(event, GROUND_RIPPLES), partial);
            any = true;
        }
        if (any) BUFFERS.endBatch(GROUND_RIPPLES);
        if (ExcaliburLakeWake.active()) {
            ExcaliburLakeWake.spray(new Frame(event, WORLD_LIGHT), partial);
            BUFFERS.endBatch(WORLD_LIGHT);
        }
    }

    static boolean windActive() {
        for (var a : ACTIVE) if (a.drawsAir()) return true;
        if(world!=null)for(var p:world.players())if(p.isUsingItem() && ExcaliburGleam.charging(p,p.getUsedItemHand()))return true;
        return false;
    }

    private static void drawAir(RenderLevelStageEvent event, ClientLevel level, float partial) {
        ExcaliburWindMesh air=null;
        for(var player:level.players()) {
            if(!player.isUsingItem() || !player.onGround())continue;
            float age=ExcaliburGleam.charge(player,player.getUsedItemHand(),partial);
            if(age<8)continue;
            if(air==null)air=new ExcaliburWindMesh(event);
            ExcaliburSunlight.chargeFloor(air,player.getPosition(partial),age);
        }
        for (var a:ACTIVE) {
            if (!a.drawsAir()) continue;
            double age=a.age(level.getGameTime())+partial;
            if(age<0 || age>=a.cue.kind().ticks) continue;
            Vec3 p=a.cue.end();
            if(event.getCamera().getPosition().distanceToSqr(p)>72*72) continue;
            if(air==null)air=new ExcaliburWindMesh(event);
            if(a.ground!=null) {
                ExcaliburSunlight.draw(air,a.ground,age);
                continue;
            }
            if(a.cue.kind()==ExcaliburEffects.Kind.BLINK) {
                ExcaliburSunlight.blink(air,a.cue,age/a.cue.kind().ticks);
                continue;
            }
            if(a.wave!=null) {
                a.wave.draw(air,age);
                continue;
            }
            var player=level.getEntity(a.cue.owner());
            Vec3 d=player!=null?player.getViewVector(partial):new Vec3(0,0,1);
            double t=age/a.cue.kind().ticks;
            if(a.crescent!=null) {
                ExcaliburActionFx.manaWake(air,a.crescent,t);
            } else if(a.cue.kind()==ExcaliburEffects.Kind.DASH || a.cue.kind()==ExcaliburEffects.Kind.PARRY) {
                ExcaliburActionFx.draw(air,a.cue,t);
            } else if(a.cue.kind()==ExcaliburEffects.Kind.WIND_HIT) {
                ExcaliburWindBlast.echo(air,p,d,t,.76,false,a.cue.owner());
                for(int j=0;j<12;j++){
                    Vec3 edge=air.f.right.scale(Math.cos(2.4*j)).add(air.f.up.scale(Math.sin(2.4*j)));
                    air.fleck(p.add(edge.scale(.13+t*(.63+.34*ExcaliburWindMesh.seed(j)))),edge.scale(.18*(1-t)),
                            .041,ExcaliburWindMesh.WHITE,1-t);
                }
            } else if(player!=null && event.getCamera().getPosition().distanceToSqr(p)>1.4) {
                double phase=a.cue.kind()==ExcaliburEffects.Kind.VEIL?1-t:t;
                ExcaliburWindBlast.echo(air,player.getPosition(partial).add(0,1,0),
                        new Vec3(0,1,0),phase,1.27,false,a.cue.owner());
            }
        }
        if(air!=null)BUFFERS.endBatch(ExcaliburWindMesh.AIR);
    }

    static void radiance(RenderLevelStageEvent event,ClientLevel level,float partial){
        if(windActive())drawAir(event,level,partial);
        // Alpha-sensitive glints and ripples must not be cut out by an opaque pack pass.
        boolean pack=ShaderPackCompat.active();
        Frame light=pack ? ExcaliburGroundSparks.draw(event,level,partial) : null;
        for(var active:ACTIVE){
            if(active.cue.kind()!=ExcaliburEffects.Kind.BEAM)continue;
            double age=active.age(level.getGameTime())+partial;
            if(age<0 || age>=BEAM_END)continue;
            if(light==null)light=new Frame(event,true);
            draw(light,level,active,age,partial);
        }
        if(light!=null)BUFFERS.endBatch(WORLD_LIGHT);
        if (pack) drawRipples(event, partial);
        ExcaliburRadiance.draw(event,level,partial);
    }

    private static void draw(Frame f, ClientLevel level, Active active, double age, float partial) {
        var e = active.cue;
        double t = Mth.clamp(age / e.kind().ticks, 0, 1);
        switch (e.kind()) {
            case BEAM -> {
                if (age < BEAM_END) beam(f, e.path(), age);
            }
            case WIND, WIND_HIT, VEIL, REVEAL, DASH, AIR_CUT, GOLD_CUT, PARRY, BLINK, SUNWAVE -> { /* resolved after the scene pass */ }
            case HIT -> {
                double angle = e.owner() * 1.13 + (active.born % 8) * .47;
                f.sprite(SCRATCH, e.end(), .46 + t * .95, angle + .6 * t, GOLD, 1 - t);
                f.sprite(STAR, e.end(), .43 * (1 - t), angle, IVORY, .94 * (1 - t));
            }
            case SANCTUARY, HEAL -> {
                var owner = level.getEntity(e.owner());
                if (owner == null || !owner.isAlive()) return;
                var center = owner.getPosition(partial).add(0, owner.getBbHeight() * .52, 0);
                avalon(f, center, t, e.kind() == ExcaliburEffects.Kind.SANCTUARY);
            }
        }
    }

    // Third-person sockets are camera-relative render coordinates from this world's entity pass.
    record ChargeSocket(Vec3 foot,Vec3 tip) {}
    static ChargeSocket socket(int entity){return SKY_FEET.get(entity);}
    static void flushRadiance(){BUFFERS.endBatch(ExcaliburRadiance.LAYER);}
    private static final Map<Integer, ChargeSocket> SKY_FEET = new HashMap<>();

    @SubscribeEvent public static void clearSkyFeet(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS
                && !ShaderPackCompat.shadowPass()) {
            SKY_FEET.clear();
            ExcaliburWindBlade.beginWorld(event.getPoseStack().last().pose(),event.getCamera().getPosition());
        }
    }

    static void chargeAt(MultiBufferSource buffers, double age, Vec3 root, Vec3 tip, boolean firstPerson, int owner) {
        if (ShaderPackCompat.shadowPass()) return;
        Vec3 blade = tip.subtract(root);
        double length = blade.length();
        if (length < .001) return;
        double chant = age - ExcaliburChant.PREPARE_TICKS;
        if (!firstPerson) SKY_FEET.put(owner, new ChargeSocket(root, tip));
        // Render in the hand pass so the light follows the actual first-person FOV,
        // equip transform and arm, independently of the camera's world projection.
        if (firstPerson && chant > 96) ExcaliburRadiance.hand(buffers, root, tip, chant);
    }

    static final int RELEASE_VISUAL_TICKS = 84;
    private static final int HIT_CROWN_START = ExcaliburEffects.IMPACT_DELAY_TICKS, BEAM_END = 24;
    private static final int BEAM_SIDES = 32;
    private static final int COIL_AMBER = 0xffa32e;

    static double beamReach(double age) {
        return ExcaliburGroundPath.reach(age);
    }

    static double beamTail(double age) {
        return smooth((age - 7.75) / 11.75);
    }

    private static double smooth(double x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    @SubscribeEvent
    public static void impactShake(ViewportEvent.ComputeCameraAngles event) {
        if (ACTIVE.isEmpty() || world == null || Minecraft.getInstance().level != world) return;
        double setting = VfxClientConfig.EXCALIBUR_IMPACT_SHAKE.get();
        if (setting <= 0) return;
        Vec3 eye = event.getCamera().getPosition();
        double yaw = 0, pitch = 0, roll = 0;
        for (Active active : ACTIVE) {
            var cue = active.cue;
            if (cue.kind() != ExcaliburEffects.Kind.BEAM || cue.hitFace() == null) continue;
            double age = active.age(world.getGameTime()) + event.getPartialTick() - HIT_CROWN_START;
            double lifetime = RELEASE_VISUAL_TICKS - HIT_CROWN_START;
            if (age < 0 || age >= lifetime) continue;
            double distance = eye.distanceTo(cue.end());
            if (distance >= ExcaliburEffects.IMPACT_SHAKE_RANGE) continue;
            double strength = (1 - smooth(distance / ExcaliburEffects.IMPACT_SHAKE_RANGE))
                    * smooth((age + .15) / 1.15);
            double strike = strength * Math.exp(-age * .16);
            double rumble = strength * smooth(age / 5) * (1 - smooth((age - lifetime + 6) / 6));
            double side = (cue.owner() & 1) == 0 ? 1 : -1;
            pitch += strike * (2.65 * Math.cos(age * 1.15) + .72 * Math.sin(age * 1.83))
                    + rumble * (.76 * Math.sin(age * .64) + .27 * Math.sin(age * 1.03));
            yaw += side * (strike * 1.35 * Math.sin(age * 1.62) + rumble * .53 * Math.sin(age * .72));
            roll += side * (strike * .78 * Math.sin(age * 1.28) + rumble * .25 * Math.cos(age * .58));
        }
        // These offsets affect the rendered view only. Multiple nearby strikes share an upper limit.
        event.setPitch(event.getPitch() + (float)(setting * Mth.clamp(pitch, -4, 4)));
        event.setYaw(event.getYaw() + (float)(setting * Mth.clamp(yaw, -2.5, 2.5)));
        event.setRoll(event.getRoll() + (float)(setting * Mth.clamp(roll, -1.4, 1.4)));
    }

    private static void beam(Frame f, ExcaliburGroundPath path, double age) {
        Vec3 axis = path.forward, vertical = new Vec3(0, 1, 0), lateral = axis.cross(vertical);
        double length = path.length;
        Vec3 forward = f.up.cross(f.right);
        double depthSpan = length * axis.dot(forward);
        double tail = beamTail(age), reach = beamReach(age);
        if (reach <= tail) return;

        double fade = 1 - smooth((age - HIT_CROWN_START) / (BEAM_END - HIT_CROWN_START));
        Vec3 broadside = f.side(path.core((tail + reach) * .5), axis);
        double bulb = Math.min(3.0 / length, reach * .60);
        if (bulb >= tail && bulb <= reach) {
            Vec3 center = path.core(bulb);
            double size = Math.min(5.5, .60 * center.subtract(f.camera).dot(forward));
            if (size > .25) f.sprite(GLOW, center, size, 0, 0xffb022, .77 * fade);
        }
        Vec3[] previous = null;
        Vec3 previousCenter = null;
        double previousWidth = 0, previousS = 0, previousAlpha = 0;
        double span = length * (reach - tail);
        double rootBlend = Math.min(tail > 0 ? 2.15 : 1.07, span * .38);
        double tipBlend = Math.min(3.2, span * .4);
        int sections = 36;
        for (int j = 0; j <= sections; j++) {
            // Cosine spacing keeps enough samples at both ends even on a long cast.
            double station = .5 - .5 * Math.cos(Math.PI * j / sections);
            double s = tail + (reach - tail) * (depthSpan >= 0 ? 1 - station : station);
            Vec3 center = path.core(s);
            double distance = s * length;
            double launch = smooth((s - tail) * length / rootBlend);
            double arrival = smooth((reach - s) * length / tipBlend);
            double eye = center.subtract(f.camera).dot(forward);
            if (eye < .32) { previous = null; continue; }
            double coverage = Math.sqrt(launch * arrival) * smooth((eye - .55) / 2.18);
            double root = (.075 + .925 * smooth(distance / Math.min(3.1, length * .45))) * (.08 + .92 * launch);
            double tip = .035 + .965 * arrival;
            double spread = ExcaliburGroundPath.expansion(distance);
            double radius = (1.72 + (ExcaliburGroundPath.HALF_WIDTH * .77 - 1.72) * spread) * root * tip;
            // Open away from the lens. The bottom edge stays below grade while
            // the upper half rises into the golden front, even in a side view.
            radius = Math.min(radius, eye * (.175 + .22 * smooth((eye - 6) / 15))) * (.86 + .14 * fade);
            double height = radius * (1.28 - .42 * spread);
            center = center.add(0, .51 * radius * spread, 0);
            Vec3[] next = new Vec3[BEAM_SIDES];
            for (int i = 0; i < next.length; i++) {
                double a = i * TAU / next.length;
                double angle = a + .125 * Math.sin(s * 13 - age * .17);
                double lobe = 1 + .10 * Math.sin(3 * a + s * 11 - age * .12)
                        + .048 * Math.cos(5 * a - s * 9 + age * .08);
                next[i] = center.add(lateral.scale(Math.cos(angle) * radius * lobe))
                        .add(vertical.scale(Math.sin(angle) * height * lobe));
            }
            if (previous != null) {
                f.ribbon(previousCenter, center, broadside.scale(previousWidth * 1.53),
                        broadside.scale(radius * 1.53), 0xffb82a, .39 * fade * previousAlpha, .39 * fade * coverage);
                for (int i = 0; i < next.length; i++) {
                    int k = (i + 1) % next.length;
                    Vec3 a = previous[i], b = next[i], c = next[k], d = previous[k];
                    Vec3 outward = b.subtract(a).cross(d.subtract(a));
                    if (outward.dot(a.subtract(previousCenter)) < 0) outward = outward.reverse();
                    double facing = outward.normalize().dot(f.camera.subtract(a).normalize());
                    if (facing <= 0) continue;
                    int alpha = (int)(255 * fade * (.26 + .73 * smooth(facing / .31)));
                    int aa = (int)(alpha * previousAlpha), ab = (int)(alpha * coverage);
                    beamFluteVertex(f, a, previousS, i, age, aa);
                    beamFluteVertex(f, b, s, i, age, ab);
                    beamFluteVertex(f, c, s, i + 1, age, ab);
                    beamFluteVertex(f, d, previousS, i + 1, age, aa);
                }
            }
            previous = next;
            previousCenter = center;
            previousWidth = radius;
            previousAlpha = coverage;
            previousS = s;
        }
        // Three shorter folds peel from the root and return into the stream. They read edge-on in the rear shot.
        for (int fold = 0; fold < 3; fold++) {
            double extent = Math.min(5.4 + .72 * fold, length * .80);
            Vec3 last = null, lastHalf = null;
            double lastGain = 0;
            for (int j = 0; j <= 16; j++) {
                double u = j / 16.0, s = (.14 + .86 * u) * extent / length;
                if (s < tail || s > reach) continue;
                double swell = Math.sin(Math.PI * u);
                double angle = fold * TAU / 3 + .30 * Math.sin(age * .13 + fold) + .90 * u;
                double z = path.core(s).subtract(f.camera).dot(forward);
                if (z < .36) { last = null; continue; }
                double r = Math.min((.42 + 1.03 * swell) * (.74 + .26 * u), z * .16);
                Vec3 p = path.core(s).add(lateral.scale(Math.cos(angle) * r))
                        .add(vertical.scale(Math.sin(angle) * r * 1.38 + .13 * swell));
                double edge = smooth(Math.min(s - tail, reach - s) * length / 1.24);
                double gain = fade * edge * smooth(swell * 2.2);
                Vec3 half = f.side(p, axis).scale((.08 + fold * .025) * swell * Math.sqrt(edge));
                if (last != null) {
                    f.ribbon(last, p, lastHalf.scale(2.3), half.scale(2.3), COIL_AMBER, .70 * lastGain, .70 * gain);
                    f.ribbon(last, p, lastHalf, half, 0xfff4a3, .96 * lastGain, .96 * gain);
                }
                lastGain = gain;
                last = p;
                lastHalf = half;
            }
        }
        // In the rear view this small tilted glint hangs over the advancing end just before contact.
        double glint = Math.sin(Math.PI * smooth((age - HIT_CROWN_START + 6) / 6));
        if (glint > .01) {
            Vec3 head = path.core(reach);
            f.sprite(STAR, head.add(vertical.scale(.35)), Math.min(6.5, Math.max(0, head.subtract(f.camera).dot(forward)) * .36),
                    .27, 0xfff9df, glint);
        }
    }

    private static void beamFluteVertex(Frame f, Vec3 p, double s, int flute, double age, int alpha) {
        double a = TAU * flute / BEAM_SIDES;
        double heat = .65 + .17 * Math.sin(3 * a + 8 * s - age * .09)
                + .19 * Math.cos(5 * a - 11 * s + age * .07) + .12 * Math.cos(a - .9);
        int green = 132 + (int)(123 * smooth((heat - .17) / .63));
        int blue = 7 + (int)(233 * smooth((heat - .43) / .54));
        float u = (float)((.5 + 128 * (.16 + 2.55 * s + 1 - fraction(age / 19))) / 512);
        float v = (float)((384.5 + 127.0 * flute / BEAM_SIDES) / 512);
        f.vertex(p, u, v, 0xff0000 | green << 8 | blue, alpha);
    }

    private static void avalon(Frame f, Vec3 center, double t, boolean ward) {
        double fade = Math.min(1, t * (ward ? 13 : 7)) * Math.min(1, (1 - t) * (ward ? 10 : 4));
        if (ward) {
            double r = 1.42 * (.44 + .56 * Math.min(1, 13 * t));
            Vec3 x = new Vec3(1, 0, 0), z = new Vec3(0, 0, 1);
            f.ring(center.add(0, -.8, 0), x, z, r * .80, .054, GOLD, .82 * fade);
            f.ring(center.add(0, .85, 0), x, z, r * .68, .025, IVORY, .55 * fade);
            for (int j = 0; j < 3; j++) {
                double a = t * 2.5 + j * Math.PI / 3;
                Vec3 horizontal = new Vec3(Math.cos(a), 0, Math.sin(a));
                Vec3 tilted = new Vec3(-.30 * Math.sin(a), .954, .30 * Math.cos(a));
                f.ring(center, horizontal, tilted, r, .037, j == 1 ? IVORY : GOLD, .63 * fade);
            }
            f.sprite(SIGIL, center, r * 1.65, .22 + t * .64, GOLD, .18 * fade);
        }
        for (int i = 0; i < (ward ? 15 : 9); i++) {
            double flight = fraction(t * (ward ? 3 : .8) + i * .618034);
            double a = i * 2.39996 + flight * .68, radius = ward ? 1.04 : .46;
            Vec3 p = center.add(Math.cos(a) * radius, (flight - .5) * 2.2, Math.sin(a) * radius);
            f.sprite(GLINT, p, .08 + Math.sin(Math.PI * flight) * .18, a, ward ? IVORY : MINT,
                    Math.sin(Math.PI * flight) * fade);
        }
    }

    private static double fraction(double value) { return value - Math.floor(value); }

    private static Vec3 perpendicular(Vec3 direction) {
        Vec3 axis = Math.abs(direction.y) < .91 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        return direction.cross(axis).normalize();
    }

    static final class Frame {
        final Vec3 camera, right, up;
        final Matrix4f pose;
        final VertexConsumer out;
        final boolean pack;
        final Matrix3f normals;
        final NativeQuad nativeQuad;

        Frame(MultiBufferSource buffers) {
            this(buffers, MATERIAL, PACK_MATERIAL);
        }

        Frame(MultiBufferSource buffers, RenderType regular, RenderType nativeLayer) {
            camera = Vec3.ZERO;
            right = new Vec3(1, 0, 0);
            up = new Vec3(0, 1, 0);
            pose = new Matrix4f();
            pack = nativeLayer != ExcaliburWindMesh.AIR && ShaderPackCompat.active();
            normals = pack ? new Matrix3f() : null;
            nativeQuad = pack ? new NativeQuad() : null;
            out = buffers.getBuffer(pack ? nativeLayer : regular);
        }

        Frame(RenderLevelStageEvent event, boolean worldLight) {
            this(event, worldLight ? WORLD_LIGHT : MATERIAL);
        }

        Frame(RenderLevelStageEvent event, RenderType material) {
            Camera c = event.getCamera();
            camera = c.getPosition();
            pose = event.getPoseStack().last().pose();
            // The view can be rotated after Camera.setup by Forge camera hooks. Billboards
            // and near-plane clipping must agree with the matrix submitted to the GPU.
            if (material == WORLD_LIGHT || material == ExcaliburRadiance.LAYER || material == GROUND_RIPPLES
                    || material == ExcaliburWindMesh.AIR) {
                var view = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose);
                right = new Vec3(view.m00(), view.m10(), view.m20()).normalize();
                up = new Vec3(view.m01(), view.m11(), view.m21()).normalize();
            } else {
                Vector3f left = c.getLeftVector(), top = c.getUpVector();
                right = new Vec3(-left.x(), -left.y(), -left.z());
                up = new Vec3(top.x(), top.y(), top.z());
            }
            pack = material == MATERIAL && ShaderPackCompat.active();
            normals = pack ? event.getPoseStack().last().normal() : null;
            nativeQuad = pack ? new NativeQuad() : null;
            out = pack ? Minecraft.getInstance().renderBuffers().bufferSource().getBuffer(PACK_MATERIAL)
                    : BUFFERS.getBuffer(material);
        }

        Vec3 side(Vec3 midpoint, Vec3 direction) {
            Vec3 cross = direction.cross(midpoint.subtract(camera));
            return cross.lengthSqr() < 1.0e-7 ? perpendicular(direction) : cross.normalize();
        }

        void stroke(Vec3 a, Vec3 b, double width, int color, double opacity) {
            Vec3 d = b.subtract(a);
            if (d.lengthSqr() < .0000001) return;
            Vec3 half = side(a.lerp(b, .5), d.normalize()).scale(width);
            ribbon(a, b, half, half, color, opacity);
        }

        void ribbon(Vec3 a, Vec3 b, Vec3 halfA, Vec3 halfB, int color, double opacity) {
            quad(BAND, a.subtract(halfA), b.subtract(halfB), b.add(halfB), a.add(halfA), color, opacity);
        }

        void ribbon(Vec3 a, Vec3 b, Vec3 halfA, Vec3 halfB, int color, double start, double end) {
            quad(BAND, a.subtract(halfA), b.subtract(halfB), b.add(halfB), a.add(halfA), color, start, end);
        }

        void ring(Vec3 center, Vec3 u, Vec3 v, double radius, double width, int color, double opacity) {
            Vec3 last = u;
            for (int i = 1; i <= 32; i++) {
                double a = (TAU / 32) * i;
                Vec3 radial = u.scale(Math.cos(a)).add(v.scale(Math.sin(a)));
                ribbon(center.add(last.scale(radius)), center.add(radial.scale(radius)),
                        last.scale(width), radial.scale(width), color, opacity);
                last = radial;
            }
        }

        void chargeSpark(Vec3 point, double size, double rotation, boolean pale, double opacity) {
            sprite(GLINT, point, size, rotation, pale ? IVORY : GOLD, opacity);
        }

        void sprite(int tile, Vec3 p, double size, double rotation, int color, double opacity) {
            if (size < .01 || opacity < .01) return;
            double x = .5 * size * Math.cos(rotation), y = .5 * size * Math.sin(rotation);
            Vec3 h = right.scale(x).add(up.scale(y)), v = up.scale(x).subtract(right.scale(y));
            quad(tile, p.subtract(h).subtract(v), p.add(h).subtract(v), p.add(h).add(v), p.subtract(h).add(v),
                    color, opacity);
        }

        void plane(int tile, Vec3 center, Vec3 u, Vec3 v, double radius, int color, double opacity) {
            Vec3 h = u.scale(radius), w = v.scale(radius);
            quad(tile, center.subtract(h).subtract(w), center.add(h).subtract(w),
                    center.add(h).add(w), center.subtract(h).add(w), color, opacity);
        }

        void quad(int tile, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, double opacity) {
            quad(tile, a, b, c, d, color, opacity, opacity);
        }

        private void quad(int tile, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, double start, double end) {
            if (Math.max(start,end) < .003) return;
            // Half-texel inset prevents filtering from bleeding between the atlas cells.
            float u = (tile % 4 * 128 + .5f) / 512, v = (tile / 4 * 128 + .5f) / 512, span = 127f / 512;
            int aa = Mth.clamp((int)(start * 255), 0, 255);
            int ab = Mth.clamp((int)(end * 255), 0, 255);
            vertex(a, u, v + span, color, aa);
            vertex(b, u + span, v + span, color, ab);
            vertex(c, u + span, v, color, ab);
            vertex(d, u, v, color, aa);
        }

        void vertex(Vec3 p, float u, float v, int color, int alpha) {
            if (pack) {
                nativeQuad.vertex(p, u, v, color, alpha);
                return;
            }
            out.vertex(pose, (float)(p.x - camera.x), (float)(p.y - camera.y), (float)(p.z - camera.z))
                    .color(color >> 16 & 255, color >> 8 & 255, color & 255, alpha)
                    .uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                    .normal(0, 1, 0).endVertex();
        }

        // Supply real face normals to normal-aware shader packs, including tapered strips.
        private final class NativeQuad {
            final Vec3[] positions = new Vec3[4];
            final float[] us = new float[4], vs = new float[4];
            final int[] colors = new int[4], alphas = new int[4];
            int size;
            void vertex(Vec3 p, float u, float v, int color, int alpha) {
                positions[size] = p; us[size] = u; vs[size] = v; colors[size] = color; alphas[size++] = alpha;
                if (size < 4) return;
                size = 0;
                Vec3 a = positions[0], b = positions[1], c = positions[2], d = positions[3];
                double ax = c.x-a.x, ay = c.y-a.y, az = c.z-a.z, bx = d.x-b.x, by = d.y-b.y, bz = d.z-b.z;
                double x = ay*bz-az*by, y = az*bx-ax*bz, z = ax*by-ay*bx;
                double length = Math.sqrt(x*x+y*y+z*z);
                if (length < 1e-10) { x = 0; y = 1; z = 0; }
                else {
                    // Ribbons and plumes are two-sided. Shade the face visible to this camera.
                    double scale = ((camera.x-a.x)*x+(camera.y-a.y)*y+(camera.z-a.z)*z < 0 ? -1 : 1) / length;
                    x *= scale; y *= scale; z *= scale;
                }
                for (int i = 0; i < 4; i++) {
                    Vec3 point = positions[i]; int rgb = colors[i];
                    out.vertex(pose, (float)(point.x-camera.x), (float)(point.y-camera.y), (float)(point.z-camera.z))
                            .color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, alphas[i]).uv(us[i], vs[i])
                            .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                            .normal(normals, (float)x, (float)y, (float)z).endVertex();
                }
            }
        }
    }
}
