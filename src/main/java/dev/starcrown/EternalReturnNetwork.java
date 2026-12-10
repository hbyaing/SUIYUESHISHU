package dev.starcrown;

import java.util.Optional;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.*;

public final class EternalReturnNetwork {
    public record Action() {}
    public record Rewind(int entityId) {}
    public static void rewind(ServerPlayer p) {
        SevenNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(()->p),new Rewind(p.getId()));
    }
    // Keep the renderer's historical book predicate separate from the two worn items required for curse reversal.
    public record State(boolean worn,int kindling,int seeds,int recursions,boolean resonant,int activeTicks,boolean curseReversed,long scars) {
        public static final State EMPTY=new State(false,0,0,0,false,0,false,0);
        static void encode(State s,FriendlyByteBuf b){b.writeBoolean(s.worn);b.writeVarInt(s.kindling);b.writeVarInt(s.seeds);
            b.writeVarInt(s.recursions);b.writeBoolean(s.resonant);b.writeVarInt(s.activeTicks);b.writeBoolean(s.curseReversed);b.writeVarLong(s.scars);}
        static State decode(FriendlyByteBuf b){return new State(b.readBoolean(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean(),
                b.readVarInt(),b.readBoolean(),b.readVarLong());}
    }
    private static final java.util.Map<ServerPlayer,State> LAST=new java.util.WeakHashMap<>();
    public static void forget(ServerPlayer p){LAST.remove(p);}
    public static void sync(ServerPlayer p){
        var halo=EternalReturn.equipped(p);
        boolean worn=!halo.isEmpty()&&p.isAlive()&&!p.isRemoved();
        boolean strictBook=worn&&EternalReturn.bookWorn(p);
        var s=new State(worn,EternalReturn.kindling(halo),EternalReturn.seeds(p,strictBook),EternalReturn.turns(p),EternalReturn.bookPresent(p),
                !worn?0:(int)Math.min(EternalReturn.RELEASE_TICKS,Math.max(0,EternalReturn.data(p).getLong(EternalReturn.RELEASE_UNTIL)-EternalReturn.now(p))),
                strictBook,EternalReturn.scars(p));
        if(!s.equals(LAST.put(p,s)))SevenNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),s);
    }
    // Shift+right in vanilla uses QUICK_MOVE and never reaches Item's secondary-click hook.
    // Only a real player storage slot or the real functional head slot accepts this destructive gesture.
    public record Bulk(int menu,int rev,int slot,int item,int count) {
        static void encode(Bulk s,FriendlyByteBuf b){b.writeVarInt(s.menu);b.writeVarInt(s.rev);b.writeVarInt(s.slot);b.writeVarInt(s.item);b.writeVarInt(s.count);}
        static Bulk decode(FriendlyByteBuf b){return new Bulk(b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt());}
        void apply(ServerPlayer p){
            var m=p.containerMenu;
            if(p.isSpectator()||menu!=m.containerId||rev!=m.getStateId()||!m.stillValid(p)||slot<0||slot>=m.slots.size())return;
            var target=m.getSlot(slot);var cursor=m.getCarried();
            if(!EternalReturnItem.writableFuelSlot(p,target)||!target.mayPickup(p)||!target.allowModification(p)
                    ||cursor.isEmpty()||cursor.is(StarcrownDoll.ETERNAL_RETURN.get())
                    ||net.minecraft.world.item.Item.getId(cursor.getItem())!=item||cursor.getCount()!=count)return;
            EternalReturn.burn(p,target.getItem(),cursor,count);if(cursor.isEmpty())m.setCarried(net.minecraft.world.item.ItemStack.EMPTY);
            target.setChanged();m.broadcastChanges();
        }
    }
    public static void register() {
        SevenNetwork.CHANNEL.registerMessage(14,Bulk.class,Bulk::encode,Bulk::decode,(a,supplier)->{
            var c=supplier.get();c.enqueueWork(()->{var p=c.getSender();if(p!=null)a.apply(p);});c.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        SevenNetwork.CHANNEL.registerMessage(7,Action.class,(a,b)->{},b->new Action(),(a,supplier)->{
            var context=supplier.get();context.enqueueWork(()->{var p=context.getSender();if(p==null||EternalReturn.equipped(p).isEmpty())return;
                var d=EternalReturn.data(p);long time=EternalReturn.now(p);
                if(d.contains("last_action")&&time-d.getLong("last_action")<4)return;
                d.putLong("last_action",time);EternalReturn.action(p);
            });context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        SevenNetwork.CHANNEL.registerMessage(8,State.class,State::encode,State::decode,(s,supplier)->{
            var context=supplier.get();context.enqueueWork(()->net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(
                    net.minecraftforge.api.distmarker.Dist.CLIENT,()->()->EternalReturnClient.receive(s)));
            context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        SevenNetwork.CHANNEL.registerMessage(9,Rewind.class,(s,b)->b.writeVarInt(s.entityId()),b->new Rewind(b.readVarInt()),(s,supplier)->{
            var context=supplier.get();context.enqueueWork(()->net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(
                    net.minecraftforge.api.distmarker.Dist.CLIENT,()->()->EternalReturnClient.rewind(s.entityId())));
            context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
}
