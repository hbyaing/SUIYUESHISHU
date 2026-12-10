package dev.starcrownqa;

import static dev.starcrownqa.EternalReturnTests.*;
import dev.starcrown.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraftforge.gametest.*;
import top.theillusivec4.curios.common.inventory.container.CuriosContainerV2;

@GameTestHolder("eternalreturnqa") @PrefixGameTestTemplate(false)
public final class EternalOfferingMenuTest {
    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=70)
    public static void clickProductionCurioSlotAndAuthenticateBulk(GameTestHelper h) throws Exception {
        var p=player(h);
        try {
            var halo=equip(p);
            var menu=new CuriosContainerV2(31,p.getInventory());p.containerMenu=menu;
            var slot=menu.slots.stream().filter(s->s.container!=p.getInventory()&&EternalReturnItem.writableFuelSlot(p,s))
                    .findFirst().orElseThrow(()->new AssertionError("real functional Curios menu slot"));
            menu.setCarried(new ItemStack(Items.COBBLESTONE,5));
            menu.clicked(slot.index,1,ClickType.PICKUP,p);
            check(h,menu.getCarried().getCount()==4&&EternalReturn.kindling(halo)==1,"real Curios menu right click burns one");
            var method=EternalReturnNetwork.Bulk.class.getDeclaredMethod("apply",ServerPlayer.class);
            method.setAccessible(true);
            var cobble=Item.getId(Items.COBBLESTONE);
            method.invoke(new EternalReturnNetwork.Bulk(menu.containerId,menu.getStateId(),slot.index,cobble,3),p);
            check(h,menu.getCarried().getCount()==4&&EternalReturn.kindling(halo)==1,"forged count can't consume the actual cursor");
            var legal=new EternalReturnNetwork.Bulk(menu.containerId,menu.getStateId(),slot.index,cobble,4);
            method.invoke(legal,p);method.invoke(legal,p);
            check(h,menu.getCarried().isEmpty()&&EternalReturn.kindling(halo)==5,"valid bulk once; packet replay can't consume anything else");
            h.succeed();
        }finally{p.containerMenu=p.inventoryMenu;close(p);}
    }
}
