package com.betterwhips.village;

import com.betterwhips.registry.ModProfessions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Dedicated profession egg without replacing vanilla's villager spawn-egg registry. */
public final class WhipmasterSpawnEgg extends Item {
    public WhipmasterSpawnEgg(Properties properties){super(properties);}

    private boolean spawn(ServerLevel level,Player player,ItemStack stack,BlockPos pos,boolean offset,boolean invertY){
        Villager v=EntityType.VILLAGER.spawn(level,stack,player,pos,MobSpawnType.SPAWN_EGG,offset,invertY);
        if(v==null)return false;
        v.setVillagerData(v.getVillagerData().setProfession(ModProfessions.WHIPMASTER.get()).setLevel(5));
        WhipmasterVillage.initialize(v);v.refreshBrain(level);
        if(player==null||!player.getAbilities().instabuild)stack.shrink(1);
        if(player!=null)player.awardStat(Stats.ITEM_USED.get(this));
        level.gameEvent(player,GameEvent.ENTITY_PLACE,v.position());
        return true;
    }
    @Override public InteractionResult useOn(UseOnContext context){
        Level level=context.getLevel();if(level.isClientSide)return InteractionResult.SUCCESS;
        if(!(level instanceof ServerLevel server))return InteractionResult.PASS;
        BlockPos clicked=context.getClickedPos();Direction side=context.getClickedFace();
        BlockPos pos=level.getBlockState(clicked).getCollisionShape(level,clicked).isEmpty()?clicked:clicked.relative(side);
        Player player=context.getPlayer();
        if(player!=null&&(!level.mayInteract(player,pos)||!player.mayUseItemAt(pos,side,context.getItemInHand())))return InteractionResult.FAIL;
        return spawn(server,player,context.getItemInHand(),pos,true,!clicked.equals(pos)&&side==Direction.UP)?InteractionResult.CONSUME:InteractionResult.FAIL;
    }
    @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand){
        ItemStack stack=player.getItemInHand(hand);
        BlockHitResult hit=getPlayerPOVHitResult(level,player,ClipContext.Fluid.SOURCE_ONLY);
        if(hit.getType()!=HitResult.Type.BLOCK||level.getFluidState(hit.getBlockPos()).isEmpty())return InteractionResultHolder.pass(stack);
        if(level.isClientSide)return InteractionResultHolder.success(stack);
        BlockPos pos=hit.getBlockPos();
        if(!(level instanceof ServerLevel server)||!level.mayInteract(player,pos)||!player.mayUseItemAt(pos,hit.getDirection(),stack))return InteractionResultHolder.fail(stack);
        return spawn(server,player,stack,pos,false,false)?InteractionResultHolder.consume(stack):InteractionResultHolder.fail(stack);
    }
}
