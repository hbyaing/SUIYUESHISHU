package dev.starcrown;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Operator-only test shortcuts. Commands never target a player other than the executing player. */
@Mod.EventBusSubscriber(modid=StarcrownDoll.ID)
public final class EternalReturnCommands {
    private static final SimpleCommandExceptionType NO_RELIC=new SimpleCommandExceptionType(
            Component.literal("请先在 Curios 的「首饰」槽佩戴永劫回归，或把它拿在主手。"));

    @SubscribeEvent public static void register(RegisterCommandsEvent event){
        event.getDispatcher().register(Commands.literal("eternalreturn")
                .requires(source->source.hasPermission(2))
                .then(Commands.literal("debug").then(Commands.literal("max")
                        .then(Commands.literal("fuel").executes(context->max(context.getSource(),true,false)))
                        .then(Commands.literal("turns").executes(context->max(context.getSource(),false,true)))
                        .then(Commands.literal("all").executes(context->max(context.getSource(),true,true))))));
    }

    private static int max(CommandSourceStack source,boolean fuel,boolean turns) throws CommandSyntaxException {
        var player=source.getPlayerOrException();
        var relic=EternalReturn.equipped(player);
        if(relic.isEmpty())relic=player.getMainHandItem();
        if(!relic.is(StarcrownDoll.ETERNAL_RETURN.get()))throw NO_RELIC.create();

        if(fuel){
            EternalReturn.setKindling(relic,EternalReturn.CAP);
            player.getInventory().setChanged();
            player.containerMenu.broadcastChanges();
        }
        if(turns)EternalReturn.setTurns(player,EternalReturn.CAP);
        EternalReturn.updateAttributes(player);
        EternalReturnNetwork.sync(player);

        var value=String.format(java.util.Locale.ROOT,"%,d",EternalReturn.CAP);
        var fields=fuel&&turns?"柴薪与轮回":fuel?"柴薪":"轮回";
        source.sendSuccess(()->Component.literal("已将永劫回归的"+fields+"设为 "+value+"。"),false);
        return 1;
    }

    private EternalReturnCommands() {}
}
