package dev.starcrown;

import java.io.IOException;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterNamedRenderTypesEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.TextureStitchEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The guard and the charging blade share the original opaque OBJ draw and its depth. */
@Mod.EventBusSubscriber(modid = StarcrownDoll.ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public abstract class ExcaliburGold extends RenderType {
    private static final ResourceLocation FINISH = new ResourceLocation(StarcrownDoll.ID, "excalibur_gold");
    private static final ResourceLocation SPRITE = new ResourceLocation(StarcrownDoll.ID, "item/excalibur_sword_atlas");
    private static ShaderInstance shader;
    private static float left, top, right, bottom;
    private static float spriteU, spriteV, spriteWidth, spriteHeight;

    private static final RenderType ITEM = material(0);
    private static final RenderType[] CHARGE = new RenderType[194];

    private static RenderType material(int step) {
        return create("excalibur_gold_" + step, DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS, 4096, true, false, CompositeState.builder()
                        .setShaderState(new ShaderStateShard(() -> finish(step)))
                        .setTextureState(BLOCK_SHEET_MIPPED).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY)
                        .createCompositeState(true));
    }

    public static RenderType displayMaterial(RenderType original) {
        // Let the pack light the opaque grip and crossguard. The air ribbons use a separate pass.
        return original == ITEM && ShaderPackCompat.active() ? Sheets.solidBlockSheet() : original;
    }

    /** Each buffered item retains its bearer's intensity until the batch is actually drawn. */
    public static MultiBufferSource heldMaterial(MultiBufferSource buffers, LivingEntity bearer, ItemStack stack,
                                                ItemDisplayContext display, boolean leftHand, com.mojang.blaze3d.vertex.PoseStack pose) {
        if (!(stack.getItem() instanceof ExcaliburItem) || !(bearer instanceof Player player)) return buffers;
        if (!display.firstPerson() && display != ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                && display != ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) return buffers;
        var arm = leftHand ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
        var hand = arm == player.getMainArm() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        float glow=ExcaliburGleam.phase(player,hand,Minecraft.getInstance().getFrameTime());
        float closing = ExcaliburUnseal.closing(player,stack);
        if (closing>=0 && ExcaliburUnseal.front(closing)<=0) return buffers;
        if (glow<=0 && closing < 0 && (ExcaliburItem.isConcealed(stack) || ExcaliburChargePose.chantHand(player) != hand)) return buffers;
        float age = closing >= 0 ? closing : ExcaliburChargePose.chargeAge(player, Minecraft.getInstance().getFrameTime());
        // Resealing needs only the original material and the moving clip plane.
        // No new intensity-specific render types are created on this path.
        int step=glow>0 ? 65+Math.round(glow*64F) : closing>=0 ? 0 : chargeStep(age);
        var plane = closing >= 0 || ExcaliburItem.unsealing(stack)
                ? ExcaliburUnseal.plane(pose, player, stack, display, leftHand, age) : null;
        if (step==0 && plane==null) return buffers;
        boolean pack=ShaderPackCompat.active();
        RenderType metal=pack?Sheets.solidBlockSheet():ITEM;
        if(!pack && step>0 && CHARGE[step]==null)CHARGE[step]=material(step);
        return type->{
            if(type!=metal)return buffers.getBuffer(type);
            VertexConsumer result=buffers.getBuffer(pack || step==0 ? type : CHARGE[step]);
            if(pack && step>0 && !ShaderPackCompat.shadowPass())result=new LitBlade(result,step);
            if(plane!=null)result=new ExcaliburUnseal(result,plane);
            return result;
        };
    }

    private static int chargeStep(float age) {
        float chant=age-ExcaliburChant.PREPARE_TICKS;
        float power=.63F*ExcaliburChargePose.ease(age/12F)
                +.20F*ExcaliburChargePose.ease(chant/ExcaliburChant.LAST_LINE_TICK)
                +.17F*ExcaliburChargePose.ease((chant-ExcaliburChant.LAST_LINE_TICK)/45F);
        return Math.round(power*64F);
    }

    /** Send the original OBJ normals, UVs and overlay through the native material. Only blade
     * vertices brighten as the chant builds; the hilt, shield, skin and foil remain normally lit. */
    private static final class LitBlade implements VertexConsumer {
        final VertexConsumer out;
        final int level;
        final float power;
        final boolean charged;
        boolean blade, hasColor;
        int red, green, blue, alpha;
        LitBlade(VertexConsumer out, int step) {
            this.out = out;
            this.charged=step>64;
            this.power=charged?1:step/64f;
            this.level = Math.round(240 * power);
        }
        @Override public VertexConsumer vertex(double x, double y, double z) {
            hasColor = blade = false;
            out.vertex(x, y, z); return this;
        }
        @Override public VertexConsumer color(int r, int g, int b, int a) {
            // Baked quads submit COLOR immediately before UV0. Keep that order on the native
            // destination while letting atlas coordinates identify the blade and its silver edge.
            red = r; green = g; blue = b; alpha = a; hasColor = true; return this;
        }
        @Override public VertexConsumer uv(float u, float v) {
            float edge = 0;
            if (spriteWidth > 0 && spriteHeight > 0) {
                float x = (u - spriteU) * 512 / spriteWidth, y = (v - spriteV) * 1024 / spriteHeight;
                blade = (x >= 7 && x <= 217 && y >= 7 && y <= 1017)
                        || (Math.abs(x - 422.5f) < 2 && Math.abs(y - 954.4f) < 1.5f);
                if (blade && x <= 217) {
                    double width = Math.max(1.5, 103.5 * Math.sqrt(Math.max(0, Math.min(1, (y-8.5)/98))));
                    edge = (float)Math.max(0, Math.min(1, (Math.abs(x-112)/width-.64)/.30));
                }
            }
            if (hasColor) {
                if (blade) {
                    // Lightmap alone would leave no charging cue in bright sunlight.
                    out.color(Math.round(red + (255-red)*.32f*power),
                            Math.round(green*(1-power*(charged?.18f-.14f*edge:.11f-.05f*edge))),
                            Math.round(blue*(1-power*(charged?.89f-.35f*edge:.31f-.15f*edge))), alpha);
                } else out.color(red,green,blue,alpha);
            }
            out.uv(u,v); return this;
        }
        @Override public VertexConsumer overlayCoords(int u, int v) { out.overlayCoords(u,v); return this; }
        @Override public VertexConsumer uv2(int u, int v) {
            // Boost block light only. The pack still owns directional sky light and materials.
            out.uv2(blade ? Math.max(u, level) : u, v); return this;
        }
        @Override public VertexConsumer normal(float x, float y, float z) { out.normal(x,y,z); return this; }
        @Override public void endVertex() { out.endVertex(); }
        @Override public void defaultColor(int r,int g,int b,int a) { out.defaultColor(r,g,b,a); }
        @Override public void unsetDefaultColor() { out.unsetDefaultColor(); }
    }

    private ExcaliburGold(String name, VertexFormat format, VertexFormat.Mode mode, int size,
                          boolean crumbling, boolean sort, Runnable begin, Runnable end) {
        super(name, format, mode, size, crumbling, sort, begin, end);
    }

    @SubscribeEvent
    public static void types(RegisterNamedRenderTypesEvent event) {
        event.register("excalibur_gold", RenderType.solid(), ITEM);
    }

    @SubscribeEvent
    public static void programs(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), FINISH, DefaultVertexFormat.NEW_ENTITY),
                loaded -> shader = loaded);
    }

    @SubscribeEvent
    public static void atlas(TextureStitchEvent.Post event) {
        var atlas = event.getAtlas();
        if (!TextureAtlas.LOCATION_BLOCKS.equals(atlas.location())) return;
        var sprite = atlas.getSprite(SPRITE);
        spriteU = sprite.getU0();
        spriteV = sprite.getV0();
        spriteWidth = sprite.getU1() - spriteU;
        spriteHeight = sprite.getV1() - spriteV;
        left = sprite.getU(225.0 * 16 / 512);
        right = sprite.getU(508.0 * 16 / 512);
        top = sprite.getV(8.0 * 16 / 1024);
        bottom = sprite.getV(167.0 * 16 / 1024);
    }

    private static ShaderInstance finish(int step) {
        if (shader == null) return GameRenderer.getRendertypeEntityCutoutShader();
        shader.safeGetUniform("GuardUV").set(left, top, right, bottom);
        shader.safeGetUniform("SwordUV").set(spriteU, spriteV, spriteWidth, spriteHeight);
        shader.safeGetUniform("BladeCharge").set(step>64?0F:step/64f);
        shader.safeGetUniform("Surge").set(step>64?(step-65)/64f:0F);
        shader.safeGetUniform("Shimmer").set((ExcaliburVisuals.beamClock()%4800+Minecraft.getInstance().getFrameTime())/20F);
        return shader;
    }
}
