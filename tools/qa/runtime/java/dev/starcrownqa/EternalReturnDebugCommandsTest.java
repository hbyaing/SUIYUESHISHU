package dev.starcrownqa;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.starcrown.EternalReturn;
import dev.starcrown.StarcrownDoll;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("eternalreturnqa") @PrefixGameTestTemplate(false)
public final class EternalReturnDebugCommandsTest {
    private static int command(ServerPlayer player,int permission,String branch) throws CommandSyntaxException {
        return player.getServer().getCommands().getDispatcher().execute("eternalreturn debug max "+branch,
                player.createCommandSourceStack().withPermission(permission));
    }

    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=60)
    public static void debugCommandsRespectAuthorizationTargetsAndSeparateValues(GameTestHelper h) throws CommandSyntaxException {
        var p=EternalReturnTests.player(h);
        try {
            var held=new ItemStack(StarcrownDoll.ETERNAL_RETURN.get());
            var carried=new ItemStack(StarcrownDoll.ETERNAL_RETURN.get());
            EternalReturn.setKindling(held,42);
            EternalReturn.setKindling(carried,7);
            var data=EternalReturn.data(p);
            h.assertTrue(!EternalReturn.showsWings(held,false)&&EternalReturn.showsWings(held,true),
                    "below-cap fuel still requires the old visual trigger");
            data.putInt("seeds",3);
            data.putInt("recursions",17);
            p.getInventory().setItem(9,carried);
            try {
                command(p,2,"turns");
                throw new AssertionError("operator succeeded without a worn or main-hand relic");
            }catch(CommandSyntaxException error){
                h.assertTrue(error.getRawMessage().getString().contains("主手"),"missing relic has a clear error");
            }
            h.assertTrue(EternalReturn.turns(p)==17&&EternalReturn.kindling(carried)==7,"failure leaves carried relic and saved progress unchanged");

            p.setItemSlot(EquipmentSlot.MAINHAND,held);
            try {
                command(p,0,"all");
                throw new AssertionError("non-operator can run the debug command");
            }catch(CommandSyntaxException expected){}
            h.assertTrue(EternalReturn.kindling(held)==42&&EternalReturn.turns(p)==17,"permission denial is non-mutating");
            h.assertTrue(command(p,2,"turns")==1,"operator can set turns while main-hand holds relic");
            h.assertTrue(EternalReturn.turns(p)==33_550_336&&EternalReturn.kindling(held)==42,"turns reaches exact cap without touching fuel");

            // Reset the fixture's counter so the separate fuel command can prove it does not touch turns.
            data.putInt("recursions",81);
            var worn=EternalReturnTests.equip(p);
            boolean wornFlight=p.getAbilities().mayfly;
            h.assertTrue(command(p,2,"fuel")==1,"operator can max the worn relic");
            h.assertTrue(EternalReturn.kindling(worn)==33_550_336&&EternalReturn.awakened(worn)
                    &&EternalReturn.kindling(held)==42&&EternalReturn.turns(p)==81,"fuel awakens the worn relic first, and leaves turns unchanged");
            h.assertTrue(EternalReturn.showsWings(worn,false)&&!EternalReturn.active(p)&&wornFlight
                            &&p.getAbilities().mayfly&&!p.getAbilities().flying,
                    "max fuel opens the wings without transformation or forced takeoff; permission came from the slot");
            EternalReturnTests.equip(p,ItemStack.EMPTY);

            h.assertTrue(command(p,2,"all")==1,"operator can max both");
            h.assertTrue(EternalReturn.kindling(held)==33_550_336&&EternalReturn.awakened(held)
                    &&EternalReturn.turns(p)==33_550_336&&EternalReturn.kindling(carried)==7,"all uses main-hand fallback and never searches inventory");
            h.assertTrue(EternalReturn.seeds(p)==3&&!EternalReturn.active(p)&&!data.contains("divine_release_until"),
                    "debug paths do not consume seeds or activate a transformation");
            h.succeed();
        }finally{EternalReturnTests.close(p);}
    }
}
