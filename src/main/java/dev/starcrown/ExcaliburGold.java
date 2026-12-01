package dev.starcrown;

import java.io.IOException;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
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
    private static final RenderType[] CHARGE = new RenderType[65];

    private static RenderType material(int step) {
        return create("excalibur_gold_" + step, DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS, 4096, true, false, CompositeState.builder()
                        .setShaderState(new ShaderStateShard(() -> finish(step / 64F)))
                        .setTextureState(BLOCK_SHEET_MIPPED).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY)
                        .createCompositeState(true));
    }

    /** Each buffered item retains its bearer's intensity until the batch is actually drawn. */
    public static MultiBufferSource heldMaterial(MultiBufferSource buffers, LivingEntity bearer, ItemStack stack,
                                                ItemDisplayContext display, boolean leftHand) {
        if (!(stack.getItem() instanceof ExcaliburItem) || !(bearer instanceof Player player)
                || ExcaliburItem.isConcealed(stack)) return buffers;
        if (!display.firstPerson() && display != ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                && display != ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) return buffers;
        var arm = leftHand ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
        var hand = arm == player.getMainArm() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        if (ExcaliburChargePose.chantHand(player) != hand) return buffers;
        float age = ExcaliburChargePose.chargeAge(player, Minecraft.getInstance().getFrameTime());
        float chant = age - ExcaliburChant.PREPARE_TICKS;
        float power = .63F * ExcaliburChargePose.ease(age / 12F)
                + .20F * ExcaliburChargePose.ease(chant / ExcaliburChant.LAST_LINE_TICK)
                + .17F * ExcaliburChargePose.ease((chant - ExcaliburChant.LAST_LINE_TICK) / 45F);
        int step = Math.round(power * 64F);
        if (step == 0) return buffers;
        if (CHARGE[step] == null) CHARGE[step] = material(step);
        return type -> buffers.getBuffer(type == ITEM ? CHARGE[step] : type);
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

    private static ShaderInstance finish(float charge) {
        if (shader == null) return GameRenderer.getRendertypeEntityCutoutShader();
        shader.safeGetUniform("GuardUV").set(left, top, right, bottom);
        shader.safeGetUniform("SwordUV").set(spriteU, spriteV, spriteWidth, spriteHeight);
        shader.safeGetUniform("BladeCharge").set(charge);
        return shader;
    }
}
