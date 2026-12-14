package com.betterwhips.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;

final class RelayGlyphs {

    private static final int[][] FONT={
        {62,81,73,69,62},{0,66,127,64,0},{98,81,73,73,70},{34,65,73,73,54},{24,20,18,127,16},
        {39,69,69,69,57},{62,73,73,73,50},{1,113,9,5,3},{54,73,73,73,54},{38,73,73,73,62},
        {126,9,9,9,126},{127,73,73,73,54},{62,65,65,65,34},{127,65,65,65,62},{127,73,73,73,65},
        {127,9,9,9,1},{62,65,73,73,122},{127,8,8,8,127},{0,65,127,65,0},{32,64,65,63,1},
        {127,8,20,34,65},{127,64,64,64,64},{127,2,12,2,127},{127,4,8,16,127},{62,65,65,65,62},
        {127,9,9,9,6},{62,65,81,33,94},{127,9,25,41,70},{38,73,73,73,50},{1,1,127,1,1},
        {63,64,64,64,63},{31,32,64,32,31},{127,32,24,32,127},{99,20,8,20,99},{3,4,120,4,3},{97,81,73,69,67}
    };
    private static DynamicTexture atlas;
    static int texture(){
        if(atlas==null){
            NativeImage pixels=new NativeImage(128,128,true);
            for(int i=0;i<FONT.length;i++)for(int y=0;y<16;y++)for(int x=0;x<16;x++){
                int cx=(x-3)>>1,cy=(y-1)>>1;
                boolean on=cx>=0&&cx<5&&cy>=0&&cy<7&&(FONT[i][cx]&(1<<cy))!=0;
                pixels.setPixelRGBA(i%8*16+x,i/8*16+y,on?0xffffffff:0x00ffffff);
            }
            atlas=new DynamicTexture(pixels);
            Minecraft.getInstance().getTextureManager().register("relay_alphabet",atlas);
            atlas.setFilter(true,false);
        }
        return atlas.getId();
    }
}
