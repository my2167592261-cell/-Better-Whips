package com.betterwhips.item;

import com.betterwhips.network.DestructionMiningNetwork;
import com.betterwhips.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import java.util.*;

/** Server-authoritative, hold-to-drill. Only the server's initial eye ray is trusted. */
public final class DestructionWhipMining {
    public static final double REACH = 11.0;
    private static final long TIMEOUT = 12;
    private static final Map<UUID, Session> ACTIVE = new HashMap<>();
    private static final ThreadLocal<Harvest> HARVEST = new ThreadLocal<>();
    private DestructionWhipMining() {}

    public static boolean mode(Player p) {
        return p != null && p.isShiftKeyDown() && p.isAlive() && !p.isSpectator()
                && p.getMainHandItem().is(ModItems.DESTRUCTION_WHIP.get())
                && WhipHandUtil.usableHand(p, ModItems.DESTRUCTION_WHIP.get()) == net.minecraft.world.InteractionHand.MAIN_HAND;
    }
    public static BlockHitResult target(Level level, Player p, Vec3 origin, Vec3 end) {
        // Never force-load chunks along a remote tool ray.
        for (int i=0;i<=44;i++) if (!level.hasChunkAt(BlockPos.containing(origin.lerp(end,i/44.0)))) return null;
        BlockHitResult hit=level.clip(new ClipContext(origin,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p));
        return hit.getType()==HitResult.Type.BLOCK ? hit : null;
    }
    public static boolean mineable(Level level, Player p, BlockHitResult hit) {
        if (hit==null || !level.hasChunkAt(hit.getBlockPos()) || p.isSpectator()) return false;
        BlockPos pos=hit.getBlockPos(); BlockState s=level.getBlockState(pos);
        return !s.isAir() && s.getDestroySpeed(level,pos)>=0 && level.getWorldBorder().isWithinBounds(pos)
                && level.mayInteract(p,pos) && !p.blockActionRestricted(level,pos,p instanceof ServerPlayer sp ? sp.gameMode.getGameModeForPlayer() : (p.isCreative()?net.minecraft.world.level.GameType.CREATIVE:(!p.getAbilities().mayBuild?net.minecraft.world.level.GameType.ADVENTURE:net.minecraft.world.level.GameType.SURVIVAL)));
    }
    public static void input(ServerPlayer p, boolean held, boolean start) {
        if (!held || !mode(p)) { stop(p); return; }
        Session existing=ACTIVE.get(p.getUUID());
        if (existing!=null) { existing.lastInput=p.serverLevel().getGameTime(); return; }
        if (!start || p.isUsingItem()) return;
        Vec3 eye=p.getEyePosition(), dir=p.getViewVector(1).normalize();
        if(!Double.isFinite(dir.x)||!Double.isFinite(dir.y)||!Double.isFinite(dir.z)||dir.dot(dir)<0.99)return;
        BlockHitResult hit=target(p.serverLevel(),p,eye,eye.add(dir.scale(REACH)));
        if (!mineable(p.serverLevel(),p,hit)) return;
        DestructionWhipCombat.cancelForMining(p);
        if (!mode(p)) return;
        ACTIVE.put(p.getUUID(),new Session(p,eye,dir));
    }
    private static void stop(ServerPlayer p) {Session s=ACTIVE.remove(p.getUUID()); if(s!=null)s.finish(p);}
    public static void onTick(TickEvent.ServerTickEvent e) {
        if(e.phase!=TickEvent.Phase.END)return;
        for(UUID id:new ArrayList<>(ACTIVE.keySet())) {
            Session s=ACTIVE.get(id); ServerPlayer p=e.getServer().getPlayerList().getPlayer(id);
            if(p==null){s.clearCracks(); ACTIVE.remove(id); continue;}
            if(!mode(p)||p.serverLevel()!=s.level||p.getMainHandItem()!=s.tool||p.isUsingItem()||s.level.getGameTime()-s.lastInput>TIMEOUT){stop(p);continue;}
            if(!s.tick(p))stop(p);
        }
    }
    public static void onStopped(ServerStoppedEvent e) {ACTIVE.clear(); HARVEST.remove();}
    public static void onVanillaDig(PlayerInteractEvent.LeftClickBlock e) {
        if(mode(e.getEntity())) e.setCanceled(true);
    }
    // Forge fires this during vanilla destroyBlock, including vanilla loot and XP.
    // Do not collect old drops, or drops from unrelated locations.
    public static void onDrop(EntityJoinLevelEvent e) {
        Harvest h=HARVEST.get();
        if(h==null||e.loadedFromDisk()||e.getLevel()!=h.level||e.getEntity().position().distanceToSqr(Vec3.atCenterOf(h.pos))>4.0)return;
        if(e.getEntity() instanceof ItemEntity item) {
            h.owner.getInventory().add(item.getItem());
            if(item.getItem().isEmpty())e.setCanceled(true);
            else {item.setPos(h.owner.getX(),h.owner.getY()+0.1,h.owner.getZ());item.setDeltaMovement(Vec3.ZERO);}
        } else if(e.getEntity() instanceof ExperienceOrb orb) {
            orb.setPos(h.owner.getX(),h.owner.getY()+0.1,h.owner.getZ());orb.setDeltaMovement(Vec3.ZERO);
        }
    }
    private record Harvest(ServerPlayer owner,ServerLevel level,BlockPos pos){}
    private static final class Session {
        final ServerLevel level; final ItemStack tool; final Vec3 origin,dir,end;
        final int entityId; long lastInput; BlockPos block; BlockState state; float progress;
        double extension; int crack=-1; Vec3 tip;
        Session(ServerPlayer p,Vec3 origin,Vec3 dir){this.level=p.serverLevel();tool=p.getMainHandItem();this.origin=origin;this.dir=dir;end=origin.add(dir.scale(REACH));entityId=p.getId();lastInput=level.getGameTime();tip=origin;}
        void clearCracks(){if(block!=null)level.destroyBlockProgress(entityId,block,-1);block=null;crack=-1;progress=0;}
        void finish(ServerPlayer p){clearCracks();DestructionMiningNetwork.broadcast(level,p,false,tip,dir,BlockPos.ZERO);}
        boolean tick(ServerPlayer p) {
            BlockHitResult hit=target(level,p,origin,end);
            if(!mineable(level,p,hit)||p.getEyePosition().distanceToSqr(hit.getLocation())>REACH*REACH
                    ||p.getEyePosition().distanceToSqr(origin)>2.25)return false;
            // Moving while drilling must not grant a path through a newly intervening wall.
            BlockHitResult sight=target(level,p,p.getEyePosition(),hit.getLocation().add(dir.scale(.04)));
            if(sight==null||!sight.getBlockPos().equals(hit.getBlockPos()))return false;
            BlockPos pos=hit.getBlockPos(); BlockState bs=level.getBlockState(pos);
            if(!pos.equals(block)||state!=bs){clearCracks();block=pos.immutable();state=bs;}
            double depth=hit.getLocation().subtract(origin).dot(dir);
            extension=Math.min(depth,extension+2.0);tip=origin.add(dir.scale(Math.max(0,extension-0.04)));
            DestructionMiningNetwork.broadcast(level,p,true,tip,dir,pos);
            if(extension+1e-5<depth)return true;
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,bs),tip.x,tip.y,tip.z,5,.08,.08,.08,.06);
            float delta=p.isCreative()?1:bs.getDestroyProgress(p,level,pos);
            if(!Float.isFinite(delta)||delta<=0)return false;
            progress+=delta;
            int next=Math.min(9,(int)(progress*10));if(next!=crack){crack=next;level.destroyBlockProgress(entityId,pos,crack);}
            if(progress<1)return true;
            clearCracks();
            boolean success;
            HARVEST.set(new Harvest(p,level,pos));
            try {success=p.gameMode.destroyBlock(pos);} finally {HARVEST.remove();}
            // Vanilla's playerWillDestroy sends level event 2001 to nearby clients
            // except the breaker, who normally predicts it in MultiPlayerGameMode.
            // Our remote drill bypasses that prediction. Repair only the missing recipient.
            if(success && level.getBlockState(pos)!=bs)
                p.connection.send(new ClientboundLevelEventPacket(2001,pos,Block.getId(bs),false));
            return success && !tool.isEmpty();
        }
    }
}
