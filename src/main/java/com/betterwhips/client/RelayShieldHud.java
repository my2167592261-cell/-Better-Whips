package com.betterwhips.client;

import com.betterwhips.relay.RelayItem;
import com.betterwhips.relay.RelayNet.Meter;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;

import static java.lang.Math.*;

final class RelayShieldHud {
    private static final ResourceLocation ATLAS = new ResourceLocation("better_whips","textures/gui/relay_hearts.png");

    static void register(RegisterGuiOverlaysEvent e) {
        e.registerAbove(VanillaGuiOverlay.PLAYER_HEALTH.id(), "relay_shield", RelayShieldHud::hearts);
    }

    static boolean active(Meter m, double time) {
        return m != null && m.shield() > 0 && time - m.now() < m.remain();
    }

    private static boolean visible(Minecraft mc, LocalPlayer player) {
        return player != null && player == mc.getCameraEntity() && !mc.options.hideGui
            && player.isAlive() && !player.isSpectator() && RelayItem.held(player);
    }

    private static boolean domain(LocalPlayer player) {
        var duel = RelayClient.duel(player);
        return duel != null && duel.realm.owner() == player.getId();
    }

    private static void hearts(ForgeGui gui, GuiGraphics g, float partial, int w, int h) {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        var meter = RelayClient.gauge;
        if (!visible(mc,player) || !active(meter,RelayClient.now(partial))) return;
        boolean survival = gui.shouldDrawSurvivalElements();
        if (!survival && !player.isCreative()) return;

        int left = w/2 - 91, top = h - gui.leftHeight;
        int points = (int)ceil(meter.shield());
        int hearts = (points+1)/2;
        int rows = (hearts+9)/10;
        int pitch = max(3,12-max(2,rows));
        int v = domain(player) ? 11 : 0;
        int room = max(1,1+(top-18)/pitch);
        int visibleRows = min(room,rows);
        gui.leftHeight += 10 + (visibleRows-1)*pitch;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {

            for (int i=min(hearts,visibleRows*10)-1; i>=0; --i) {
                float u = points-2*i == 1 ? 22 : 33;
                g.blit(ATLAS,left+(i%10)*8,top-(i/10)*pitch,9,9,u,(float)v,11,10,44,22);
            }
            if (rows>visibleRows) {
                String value = "×"+points;
                g.drawString(mc.font,value,left+83,top-(visibleRows-1)*pitch,0xfff7f4ff,true);
            }
        } finally {
            RenderSystem.disableBlend();
        }
    }

}
