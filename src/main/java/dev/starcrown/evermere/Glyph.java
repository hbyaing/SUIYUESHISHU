package dev.starcrown.evermere;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import dev.starcrown.StarcrownDoll;

/** The altar's block state owns the two site-local bits. No global player data, entity scan or ticking. */
public class Glyph extends Block {
    public static final IntegerProperty PHASE = IntegerProperty.create("phase",0,4);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    final int bit;
    final BlockPos offset;
    Glyph(int bit, int x, int y, int z) {
        super(Properties.of().strength(-1,3600000).noLootTable().pushReaction(PushReaction.BLOCK)
            .sound(SoundType.AMETHYST).lightLevel(s -> switch (s.getValue(PHASE)) {
                case 0 -> 10; case 3 -> 15; case 4 -> 4; default -> 13;
            }));
        this.bit=bit;
        this.offset=new BlockPos(x,y,z);
        registerDefaultState(stateDefinition.any().setValue(PHASE,0).setValue(FACING,Direction.NORTH));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(PHASE,FACING); }
    @Override public BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING,r.rotate(s.getValue(FACING))); }
    @Override public BlockState mirror(BlockState s, Mirror m) { return rotate(s,m.getRotation(s.getValue(FACING))); }
    public static Rotation orientation(BlockState s) {
        return switch (s.getValue(FACING)) {
            case EAST -> Rotation.CLOCKWISE_90; case SOUTH -> Rotation.CLOCKWISE_180;
            case WEST -> Rotation.COUNTERCLOCKWISE_90; default -> Rotation.NONE;
        };
    }
    private static InteractionResult tell(Player p,String key) {
        p.displayClientMessage(Component.translatable("hint.starcrowndoll.evermere."+key).withStyle(ChatFormatting.AQUA),true);
        return InteractionResult.CONSUME;
    }
    private static void echo(ServerLevel l,BlockPos pos,boolean chord) {
        l.sendParticles(chord ? ParticleTypes.END_ROD : ParticleTypes.GLOW, pos.getX()+.5,pos.getY()+1.3,pos.getZ()+.5,
            chord?21:15,.71,.44,.71,.018);
        l.playSound(null,pos,chord ? SoundEvents.BEACON_ACTIVATE : SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.BLOCKS,1.6f,chord?1.25f:.8f);
    }
    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.isSpectator() || hand!=InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel l)) return InteractionResult.SUCCESS;
        BlockState local=l.getBlockState(pos);
        if (!local.is(this)) return InteractionResult.PASS;
        BlockPos center=pos.subtract(offset.rotate(orientation(local)));
        if (!l.hasChunkAt(center)) return tell(player,"wait");
        BlockState heart=l.getBlockState(center);
        if (!heart.is(Evermere.HEART.get()) || orientation(local)!=orientation(heart)) return tell(player,"wait");
        int stage=heart.getValue(PHASE);
        if (stage==4) return tell(player,"quiet");
        if (bit!=0) {
            int next=stage|bit;
            if (stage!=next) {
                if (!l.setBlockAndUpdate(center,heart.setValue(PHASE,next))) return tell(player,"wait");
                l.setBlockAndUpdate(pos,local.setValue(PHASE,3));
                echo(l,pos,false);
                if (next==3) echo(l,center,true);
            }
            return tell(player,next==3?"return":next==1?"spring":"tide");
        }
        if (stage!=3) return tell(player,stage==0?"both":stage==1?"spring":"tide");
        Item reward=StarcrownDoll.EXCALIBUR.get();
        if (reward==Items.AIR) return tell(player,"missing");
        int slot=player.getInventory().getFreeSlot();
        if (slot<0) return tell(player,"full");
        // All interactions are serialized by the server. Re-read state above even if the client sent stale input.
        if (!l.setBlockAndUpdate(pos,heart.setValue(PHASE,4))) return tell(player,"wait");
        player.getInventory().setItem(slot,new ItemStack(reward));
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
        echo(l,pos,true);
        player.displayClientMessage(Component.translatable("hint.starcrowndoll.evermere.receive").withStyle(ChatFormatting.GOLD),false);
        return InteractionResult.CONSUME;
    }
    @Override public void animateTick(BlockState s,Level level,BlockPos pos,RandomSource random) {
        int stage=s.getValue(PHASE);
        if (stage==4) return;
        double x=pos.getX()+.5, y=pos.getY()+1.03,z=pos.getZ()+.5;
        for(int i=0;i<(stage==3?2:1);++i) {
            double a=6.283*random.nextDouble(),r=.55+.42*random.nextDouble();
            level.addParticle(bit==1?ParticleTypes.BUBBLE:stage==3?ParticleTypes.END_ROD:ParticleTypes.GLOW,
                x+r*Math.cos(a),y+random.nextDouble()*.52,z+r*Math.sin(a),0,.026,0);
        }
    }
}
