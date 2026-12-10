package dev.starcrown;

import com.google.gson.*;
import com.mojang.logging.LogUtils;
import java.util.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.tags.TagKey;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

@Mod.EventBusSubscriber(modid=StarcrownDoll.ID)
public final class KindlingValues extends SimpleJsonResourceReloadListener {
    private static final int DEFAULT_ACCESSORY=10_000;
    static TagKey<Item> tag(String path){return TagKey.create(Registries.ITEM,new ResourceLocation(StarcrownDoll.ID,path));}
    public static final TagKey<Item> MYTHIC=tag("eternal_mythic_offerings"), SOLAR=tag("eternal_recursion_offerings"),
            BOOKS=tag("eternal_love_books"), ACCESSORIES=tag("eternal_accessory_offerings");
    private record TagPrice(TagKey<Item> tag,int price) {}
    private record Prices(int accessory,Map<ResourceLocation,Integer> items,List<TagPrice> tags) {}
    public record Offering(boolean accepted,int kindling) {
        private static final Offering REJECTED=new Offering(false,0);
    }
    private static volatile Prices prices=new Prices(DEFAULT_ACCESSORY,Map.of(),List.of());
    public KindlingValues(){super(new Gson(),"kindling_values");}
    @SubscribeEvent public static void reload(AddReloadListenerEvent e){e.addListener(new KindlingValues());}
    @Override protected void apply(Map<ResourceLocation,JsonElement> files,ResourceManager manager,ProfilerFiller profiler){
        Map<ResourceLocation,Integer> items=new HashMap<>();
        List<TagPrice> tags=new ArrayList<>();
        int accessory=DEFAULT_ACCESSORY;
        for(var entry:files.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()){
            if(!(entry.getValue() instanceof JsonObject root)){
                LogUtils.getLogger().warn("Ignoring invalid kindling pricing object {}",entry.getKey());
                continue;
            }
            if(root.has("accessory")){
                var amount=price(root.get("accessory"),entry.getKey(),"accessory");
                if(amount!=null)accessory=amount;
            }
            if(root.get("items") instanceof JsonObject values)for(var row:values.entrySet()){
                var id=ResourceLocation.tryParse(row.getKey());
                var amount=price(row.getValue(),entry.getKey(),row.getKey());
                if(id!=null&&amount!=null)items.put(id,amount);
            }
            if(root.get("tags") instanceof JsonObject values)for(var row:values.entrySet()){
                var name=row.getKey();
                var id=ResourceLocation.tryParse(name.startsWith("#")?name.substring(1):name);
                var amount=price(row.getValue(),entry.getKey(),name);
                if(id!=null&&amount!=null)tags.add(new TagPrice(TagKey.create(Registries.ITEM,id),amount));
            }
        }
        prices=new Prices(accessory,Map.copyOf(items),List.copyOf(tags));
    }
    private static Integer price(JsonElement element,ResourceLocation file,String key){
        try {return (int)Math.max(0,Math.min(EternalReturn.CAP,element.getAsLong()));}
        catch(RuntimeException error){
            LogUtils.getLogger().warn("Ignoring invalid kindling price {} in {}",key,file);
            return null;
        }
    }
    private static boolean modAccessory(ItemStack stack,ResourceLocation itemId){
        if(itemId==null||"minecraft".equals(itemId.getNamespace()))return false;
        if(stack.is(ACCESSORIES)||stack.getItem() instanceof ICurioItem||CuriosApi.getCurio(stack).isPresent())return true;
        // Exact Curios slot tags, including mod-defined slots and the wildcard Curios tag.
        // Do not run other mods' arbitrary slot validators with a null wearer.
        var slots=CuriosApi.getSlots(false);
        return stack.getTags().map(TagKey::location).anyMatch(tag->"curios".equals(tag.getNamespace())
                && ("curio".equals(tag.getPath())||slots.containsKey(tag.getPath())));
    }
    public static int value(ItemStack stack){return value(stack,false,1);}
    public static int value(ItemStack stack,boolean resonant,int count){return offering(stack,resonant,count).kindling();}
    public static Offering offering(ItemStack stack,boolean resonant,int count){
        if(stack.isEmpty()||count<=0||stack.is(StarcrownDoll.ETERNAL_RETURN.get()))
            return Offering.REJECTED;
        var config=prices;
        var itemId=ForgeRegistries.ITEMS.getKey(stack.getItem());
        Integer configured=itemId==null?null:config.items().get(itemId);
        if(configured==null)for(int index=config.tags().size()-1;index>=0;index--){
            var row=config.tags().get(index);
            if(stack.is(row.tag())){configured=row.price();break;}
        }
        boolean mythic=stack.is(MYTHIC);
        boolean accessory=configured==null&&!mythic&&modAccessory(stack,itemId);
        int base=configured!=null?configured:mythic?65_536:accessory?config.accessory():switch(stack.getRarity()){
            case COMMON->1;case UNCOMMON->16;case RARE->256;case EPIC->4096;default->65536;
        };
        // An explicit zero is not the same as a valid, fully worn-out item or overflowing the cap.
        if(base==0)return Offering.REJECTED;
        boolean equipment=!accessory&&stack.getMaxStackSize()==1 && (stack.isDamageableItem()||stack.getItem() instanceof Equipable
                ||stack.getItem() instanceof ICurioItem||stack.getTags().anyMatch(t->t.location().getNamespace().equals("curios")));
        long levels=EnchantmentHelper.getEnchantments(stack).values().stream().mapToLong(i->Math.max(0,i)).sum();
        double durability=stack.isDamageableItem()?Math.max(0,1-(double)stack.getDamageValue()/stack.getMaxDamage()):1;
        double exact=base*(equipment?4d:1)*(1+.15*levels)*durability*(resonant?1.5:1)*count;
        return new Offering(true,(int)Math.min(EternalReturn.CAP,Math.max(0,Math.floor(exact))));
    }
}
