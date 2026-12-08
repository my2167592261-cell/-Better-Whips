package com.betterwhips.config;

import com.betterwhips.network.WhipConfigNetwork;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.IOException;

public final class WhipWorldConfig {
    private static final org.slf4j.Logger LOG=com.mojang.logging.LogUtils.getLogger();
    private static Path file;
    private static WhipConfigSnapshot current;
    private static long revision;
    private static boolean writable;
    private static MinecraftServer owner;
    private WhipWorldConfig() {}
    public static void start(ServerAboutToStartEvent e) {
        owner=e.getServer(); revision=1; writable=true;
        file=owner.getWorldPath(LevelResource.ROOT).resolve("serverconfig").resolve("better_whips.properties");
        current=WhipDamageConfig.globalSnapshot();
        try {
            if(Files.exists(file)) current=WhipConfigSnapshot.decode(Files.readString(file),current,false);
            else persist(current);
        } catch(IOException|RuntimeException ex) {
            writable=false; LOG.error("Better Whips world configuration could not be loaded/saved; preserving file and disabling edits: {}",file,ex);
        }
        WhipDamageConfig.setServerValues(current);
    }
    public static void stop(ServerStoppedEvent e) {
        if(e.getServer()!=owner) return;
        current=null; file=null; owner=null; writable=false; WhipDamageConfig.setServerValues(null);
    }
    private static void persist(WhipConfigSnapshot snapshot) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp=Files.createTempFile(file.getParent(),"better_whips-", ".tmp");
        try {
            Files.writeString(temp,snapshot.encode(),StandardCharsets.UTF_8);
            try { Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
            catch(AtomicMoveNotSupportedException ex) { Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temp); }
    }
    public static boolean mayEdit(ServerPlayer player) {
        return current!=null && writable && current.allowEditing && player.getServer()==owner
                && (player.hasPermissions(2) || owner.isSingleplayerOwner(player.getGameProfile()));
    }
    public static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if(e.getEntity() instanceof ServerPlayer p) send(p,0);
    }
    public static void send(ServerPlayer p,int result) {
        if(current!=null && p.getServer()==owner) WhipConfigNetwork.send(p,current,revision,mayEdit(p),result);
    }
    public static void update(ServerPlayer p,long expected,WhipConfigSnapshot requested) {
        if(!mayEdit(p)) { send(p,2); return; }
        if(expected!=revision) { send(p,3); return; }
        try {
            // UI may not change the administrator's permission switch.
            WhipConfigSnapshot next=new WhipConfigSnapshot(current.allowEditing,requested.enchantable,requested.offhand,requested.mixedUse,requested.slow,requested.values());
            persist(next); current=next; revision++; WhipDamageConfig.setServerValues(next);
        } catch(IOException|RuntimeException ex) { LOG.error("Better Whips configuration save failed",ex); send(p,4); return; }
        for(ServerPlayer online:owner.getPlayerList().getPlayers()) send(online,online==p?1:0);
    }
}
