package dev.starcrownqa;

import dev.starcrown.EternalLoveBook;
import dev.starcrown.EternalReturn;
import dev.starcrown.KindlingValues;
import dev.starcrown.StarcrownDoll;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;

@GameTestHolder("eternalreturnqa") @PrefixGameTestTemplate(false)
@Mod.EventBusSubscriber(modid="starcrownqa",bus=Mod.EventBusSubscriber.Bus.MOD)
public final class KindlingAccessoryTest {
    private static final String[] NAMES={"kindling_ring","kindling_ordinary","kindling_override","kindling_tag_price","kindling_zero"};
    private static ResourceLocation id(String path){return new ResourceLocation("starcrownqa",path);}
    private static ItemStack make(String path){return new ItemStack(ForgeRegistries.ITEMS.getValue(id(path)));}
    @SubscribeEvent public static void fixtures(RegisterEvent event){
        event.register(ForgeRegistries.Keys.ITEMS,reg->{
            for(String name:NAMES)reg.register(id(name),new Item(new Item.Properties().stacksTo(1)));
        });
    }
    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=60)
    public static void modAccessoriesAreTenThousandByDefault(GameTestHelper h){
        var p=EternalReturnTests.player(h);
        try{
            var halo=new ItemStack(StarcrownDoll.ETERNAL_RETURN.get());
            var ring=make("kindling_ring");
            h.assertTrue(!ring.isEmpty()&&ring.getMaxStackSize()==1,"fixture is a genuine modded nonstackable accessory");
            h.assertTrue(KindlingValues.value(ring)==10000,"exactly 10000: equipment x4 must not apply a second time");
            h.assertTrue(KindlingValues.value(ring,true,1)==15000,"resonance retains +50 percent");
            h.assertTrue(KindlingValues.value(make("kindling_ordinary"))==1,"an unrelated item in the same namespace is not a Curio");
            h.assertTrue(KindlingValues.value(new ItemStack(Items.STICK))==1,"vanilla item in the same Curios tag is not a modded accessory");
            var book=new ItemStack(ForgeRegistries.ITEMS.getValue(EternalLoveBook.ID));
            h.assertTrue(KindlingValues.value(book)==10000,"book remains a legal modded accessory offering");
            h.assertTrue(KindlingValues.value(make("kindling_override"))==321*4,"item config outranks matching tag and accessory default, retains existing gear modifier");
            h.assertTrue(KindlingValues.value(make("kindling_tag_price"))==222*4,"explicit tag config outranks the accessory default");
            var zero=make("kindling_zero");
            h.assertTrue(KindlingValues.value(zero)==0&&!KindlingValues.offering(zero,false,1).accepted(),"explicit zero overrides positive tag and accessory defaults");
            h.assertTrue(KindlingValues.value(halo)==0&&!KindlingValues.offering(halo,false,1).accepted(),"halo itself remains prohibited");
            h.assertTrue(EternalReturn.burn(p,halo,zero)==0&&!zero.isEmpty()&&EternalReturn.turns(p)==0,
                    "zero override never destroys the item or triggers a special SOLAR offering");
            h.assertTrue(EternalReturn.burn(p,halo,ring)==10000&&ring.isEmpty()&&EternalReturn.kindling(halo)==10000,
                    "normal server offering pays exactly 10000");
            h.succeed();
        }finally{EternalReturnTests.close(p);}
    }
}
