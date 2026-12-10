package dev.starcrown;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

/** Inventory icon and the Curios head accessory share a single persistent fuel store. */
public final class EternalReturnItem extends Item implements ICurioItem {
    public EternalReturnItem() { super(new Properties().stacksTo(1).fireResistant().rarity(Rarity.EPIC)); }
    @Override public Component getName(ItemStack stack) {
        return super.getName(stack).copy().withStyle(style->style.withColor(0xF8CC78).withBold(true));
    }
    @Override public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> consumer) {
        consumer.accept(new net.minecraftforge.client.extensions.common.IClientItemExtensions() {
            @Override public net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return EternalHaloItemRenderer.instance();
            }
        });
    }
    @Override public boolean canEquip(SlotContext context, ItemStack stack) {
        if(!EternalReturn.functionalSlot(context))return false;
        var equipped=EternalReturn.equipped((Player)context.entity());
        return equipped.isEmpty() || equipped==stack;
    }
    @Override public boolean canEquipFromUse(SlotContext context, ItemStack stack) { return canEquip(context,stack); }
    // Old worlds may still store this relic in a now-ineligible slot. Never lock it there.
    @Override public boolean canUnequip(SlotContext context, ItemStack stack) { return true; }
    public static boolean writableFuelSlot(Player p,Slot target){
        if(p.isSpectator()||target==null||!target.getItem().is(StarcrownDoll.ETERNAL_RETURN.get()))return false;
        int index=target.getSlotIndex();
        if(target.container==p.getInventory()&&index>=0&&index<36)return true;
        if(!(target instanceof net.minecraftforge.items.SlotItemHandler slot))return false;
        var stacks=top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(p).resolve()
                .flatMap(h->h.getStacksHandler(EternalReturn.SLOT)).map(h->h.getStacks()).orElse(null);
        return stacks!=null&&slot.getItemHandler()==stacks&&index>=0&&index<stacks.getSlots()
                &&stacks.getStackInSlot(index)==target.getItem();
    }
    @Override public boolean overrideOtherStackedOnMe(ItemStack halo, ItemStack carried, Slot slot,
            ClickAction action, Player player, SlotAccess access) {
        if(action!=ClickAction.SECONDARY||carried.isEmpty()||carried.is(StarcrownDoll.ETERNAL_RETURN.get())
                ||!writableFuelSlot(player,slot)||!slot.mayPickup(player)||!slot.allowModification(player))return false;
        if(!player.level().isClientSide){
            EternalReturn.burn(player,halo,carried);if(carried.isEmpty())access.set(ItemStack.EMPTY);slot.setChanged();
        }
        return true;
    }
    @Override public List<Component> getSlotsTooltip(List<Component> tooltips, ItemStack stack) {
        // Keep Curios' native insertion point and show the one supported slot.
        return List.of(Component.translatable("er.starcrowndoll.slot",
                Component.translatable("curios.identifier.head").withStyle(ChatFormatting.YELLOW))
                .withStyle(ChatFormatting.GOLD));
    }
    @Override public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        int fuel=EternalReturn.kindling(stack);
        lines.add(Component.translatable("er.starcrowndoll.fuel",String.format(java.util.Locale.ROOT,"%,d",fuel))
                .withStyle(ChatFormatting.GOLD));
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                ()->()->EternalReturnClient.details(stack,lines));
    }
}
