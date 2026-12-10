package dev.starcrown;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;

/** Stand-in artwork only. Item tags drive the existing server-side resonance and book-slot rules. */
@Mod.EventBusSubscriber(modid = StarcrownDoll.ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class EternalLoveBook {
    public static final ResourceLocation ID = new ResourceLocation(StarcrownDoll.ID, "eternal_love_book");

    private EternalLoveBook() {}

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ForgeRegistries.Keys.ITEMS, registry ->
            registry.register(ID, new Item(new Item.Properties().stacksTo(1))));
    }

    @SubscribeEvent
    public static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTab() == StarcrownDoll.TAB.get()) {
            event.accept(ForgeRegistries.ITEMS.getValue(ID));
        }
    }
}
