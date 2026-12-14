package com.betterwhips.client;

import com.betterwhips.config.WhipShadowConfig;
import com.betterwhips.relay.RelayItem;
import com.betterwhips.relay.RelayLore;
import com.betterwhips.relay.RelayPower;
import com.betterwhips.relay.RelayNet.Stolen;
import net.minecraftforge.client.event.ScreenEvent;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.eventbus.api.*;
import java.util.List;
import java.util.ArrayList;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraftforge.event.TickEvent;

public final class RelayCard {
    private static final int WIDTH=284;
    private static final ResourceLocation RED=texture("relay/card"),ICE=texture("relay/card_ult");
    private static final ResourceLocation[] ICONS={texture("mob_effect/darkness_rise"),texture("item/crimson_relay"),
            texture("mob_effect/obliterate_cooldown"),texture("mob_effect/indestructible_cooldown"),texture("mob_effect/death_realm_cooldown")};
    private static ResourceLocation texture(String path){return new ResourceLocation("better_whips","textures/"+path+".png");}
    private static final int[] COLOR={0xffde98ff,0xffffb671,0xffff665c,0xff56e9f7,0xffbf99ff};
    private record Row(String title,String key,List<FormattedCharSequence> lines,int y){}
    private record Chip(String text,int x,int y,int width,boolean curse){}
    private static final RelayCardMotion HOVER=new RelayCardMotion();
    private RelayCard(){}

    @SubscribeEvent
    public static void frame(TickEvent.RenderTickEvent e){
        if(e.phase==TickEvent.Phase.END)HOVER.endFrame();
    }

    @SubscribeEvent
    public static void scroll(ScreenEvent.MouseScrolled.Pre e){
        if(Screen.hasShiftDown()&&!Screen.hasControlDown()&&HOVER.scroll(e.getScreen(),e.getScrollDelta()))
            e.setCanceled(true);
    }

    private static Object target(Screen screen,ItemStack stack){

        if(screen instanceof AbstractContainerScreen<?> container){
            for(var slot:container.getMenu().slots)if(slot.getItem()==stack)return slot;
        }
        return stack;
    }

    @SubscribeEvent
    public static void sound(PlaySoundEvent e){
        if(e.getSound()==null)return;
        var id=e.getSound().getLocation();
        if(id.getNamespace().equals("better_whips")&&id.getPath().startsWith("relay_vo_")&&!WhipShadowConfig.local(0))
            e.setSound(null);
    }

    @SubscribeEvent(priority=EventPriority.LOW)
    public static void tooltip(RenderTooltipEvent.Pre event){
        var stack=event.getItemStack();
        if(!(stack.getItem() instanceof RelayItem)||!WhipShadowConfig.local(1))return;
        Screen screen=Minecraft.getInstance().screen;
        double age=HOVER.hover(screen,target(screen,stack),System.nanoTime());
        if(Screen.hasControlDown())return;
        var player=Minecraft.getInstance().player;
        boolean motion=WhipShadowConfig.local(2);
        var swap=HOVER.swap(age,Screen.hasShiftDown(),motion);
        boolean held=player!=null&&player.getMainHandItem()==stack&&player.isAlive()&&!player.isSpectator();
        var meter=RelayClient.gauge;
        long now=(long)RelayClient.now(0);
        RelayPower power=held&&meter!=null&&Math.abs(now-meter.now())<=24?meter.power()
                :RelayPower.read(held?player:null,stack);
        var info=RelayClient.spoils;
        int remaining=info==null?0:info.remaining()<0?-1:(int)Math.max(0,info.remaining()-Math.max(0,now-RelayClient.received));
        if(remaining==0||player==null||!player.isAlive())info=null;
        event.setCanceled(true);
        paint(event.getGraphics(),event.getFont(),stack,event.getScreenWidth(),event.getScreenHeight(),
                event.getX(),event.getY(),swap,motion?age:0,swap.skipIntro()?1:age,power,held,info,remaining);
    }
    private static void stats(GuiGraphics g,Font f,RelayPower power){
        Component text=RelayLore.summary(power.normal(),power.speed(),power.knockback());
        float scale=Math.min(1,(WIDTH-78f)/Math.max(1,f.width(text)));
        g.pose().pushPose();
        g.pose().translate(62,35,0);g.pose().scale(scale,scale,1);
        g.drawString(f,text,0,0,0xffdbe1ed,false);g.pose().popPose();
    }
    private static String t(String key){return RelayLore.text(key).getString();}
    static void label(GuiGraphics g,Font f,String text,int x,int y,int color,int width,float size){
        float k=Math.min(size,(float)width/Math.max(1,f.width(text)));
        g.pose().pushPose();
        g.pose().translate(x,y,0);g.pose().scale(k,k,1);
        g.drawString(f,text,0,0,color,false);g.pose().popPose();
    }
    private static void crop(GuiGraphics g,ResourceLocation skin,int x,int y,int w,int h,int u,int v,int sw,int sh){
        g.blit(skin,x,y,w,h,(float)u,(float)v,sw,sh,568,256);
    }
    private static List<Chip> enchantments(ItemStack stack,Font f,int y){
        if(!stack.isEnchanted()||(stack.getTag()!=null&&
           (stack.getTag().getInt("HideFlags")&ItemStack.TooltipPart.ENCHANTMENTS.getMask())!=0))return List.of();
        List<Component> names=new ArrayList<>();
        ItemStack.appendEnchantmentNames(names,stack.getEnchantmentTags());
        List<Chip> chips=new ArrayList<>();
        int x=16,row=0;
        for(Component name:names){
            String text=name.getString();
            int width=Math.min(252,Math.max(12,f.width(text)+10));
            if(x+width>268){row++;x=16;}
            if(row>=4){
                String more=t("overflow");
                chips.add(new Chip(more,16,y+row*16,Math.min(252,f.width(more)+10),false));
                break;
            }
            var color=name.getStyle().getColor();
            chips.add(new Chip(text,x,y+row*16,width,color!=null&&color.getValue()==0xff5555));
            x+=width+4;
        }
        return chips;
    }

    private static int glyphs(FormattedCharSequence seq){
        int[] length={0};
        seq.accept((i,style,cp)->{length[0]++;return true;});
        return length[0];
    }

    private static FormattedCharSequence prefix(FormattedCharSequence seq,int n){
        return sink->{
            int[] left={n};
            return seq.accept((i,style,cp)->left[0]-- > 0&&sink.accept(i,style,cp));
        };
    }

    private static void plate(GuiGraphics g,ResourceLocation skin,int y,int h,int v,int sourceHeight,RelayCardMotion.Swap swap){
        if(h<=0)return;
        if(swap.noise()==0){crop(g,skin,0,y,WIDTH,h,0,v,568,sourceHeight);return;}
        for(int start=0;start<h;){
            int seed=(start+y)*193+swap.phase()*997;
            int end=Math.min(h,start+6+seed%15);
            int shift=(int)Math.round(((seed%13)-6)*swap.noise());
            int u=Math.max(0,-shift),w=WIDTH-Math.abs(shift);
            int lo=start*sourceHeight/h,hi=end*sourceHeight/h;
            crop(g,skin,Math.max(0,shift),y+start,w,end-start,u*2,v+lo,w*2,Math.max(1,hi-lo));
            start=end;
        }
    }
    private static void interference(GuiGraphics g,int height,RelayCardMotion.Swap swap){
        if(swap.noise()<=0)return;
        g.pose().translate(0,0,2);
        g.drawManaged(()->{
            for(int i=0;i<15;i++){
                int bits=Integer.rotateLeft((swap.phase()+37)*0x65a4929+i*0x3894d7a1,i+5);
                int x=6+Math.floorMod(bits,202),y=7+Math.floorMod(bits>>4,height-18);
                int w=Math.min(WIDTH-9-x,10+Math.floorMod(bits>>12,119));
                int alpha=(int)((100+(bits&95))*swap.noise());
                int rgb=(i%3==0?0x95faff:swap.purple()?0xff485e:0xda94ff);
                g.fill(x,y,x+w,y+1+(i%3),alpha<<24|rgb);
                g.fill(x-3,y+2,x+w-3,y+3,(alpha/2)<<24|0xffeef9);
            }
            int scan=4+(height-12)*swap.phase()/13;
            g.fill(4,scan,WIDTH-4,scan+2,(int)(195*swap.noise())<<24|0xffd4f2);
        });
    }
    static void paint(GuiGraphics g,Font f,ItemStack stack,int sw,int sh,int mx,int my,
                      RelayCardMotion.Swap swap,double time,double age,RelayPower power,boolean held,Stolen stolen,int remaining){
        boolean alt=swap.purple();
        RelayGains gains=alt?new RelayGains(f,power,held,stolen,remaining,HOVER.page()):null;
        HOVER.pages(alt?gains.pages:1);
        Row[] rows=new Row[5];
        String rarity=t("name");
        int tag=Math.min(68,f.width(rarity)+12),titleWidth=WIDTH-85-tag;
        String name=stack.getHoverName().getString();
        boolean custom=stack.hasCustomHoverName();
        boolean longName=custom&&f.width(name)>titleWidth;
        String title=longName?t("title"):name;
        int line=Math.max(10,f.lineHeight+1);
        List<FormattedCharSequence> subtitle=custom&&!alt?f.split(Component.literal(longName?name:t("title")),WIDTH-36):List.of();
        List<FormattedCharSequence> quote=alt?List.of():f.split(RelayLore.text("quote",RelayLore.voice(stack)),WIDTH-36);
        int quoteY=56+Math.min(3,subtitle.size())*line;
        int detailsY=quoteY+quote.size()*line+8;
        List<Chip> chips=alt?List.of():enchantments(stack,f,detailsY+12);
        int y=chips.isEmpty()?detailsY:chips.get(chips.size()-1).y+21;
        if(!alt)for(int i=0;i<5;i++){
            var lines=f.split(RelayLore.body(i,power),WIDTH-59);
            rows[i]=new Row(t(""+i),RelayLore.key(i).getString(),lines,y);
            y+=Math.max(34,19+line*lines.size());
        }
        int height=alt?gains.height:y+40;
        int total=0;
        for(var seq:quote)total+=glyphs(seq);
        var reveal=RelayCardMotion.reveal(age,total);
        int folded=detailsY+20;
        int visible=alt?height:76+(int)Math.round((folded-76)*reveal.header()+(height-folded)*reveal.body());

        float k=Math.min(1f,Math.min((sw-8f)/WIDTH,(sh-8f)/height));
        if(k<=0)return;
        int w=(int)Math.ceil(WIDTH*k),h=(int)Math.ceil(height*k);
        int x0=mx+10+w<=sw-3?mx+10:mx-10-w;
        x0=Math.max(3,Math.min(sw-w-3,x0));
        int y0=Math.max(3,Math.min(sh-h-3,my-18));
        int accent=alt?0xffe2a4ff:0xffff553c;
        int dim=alt?0xff703f8b:0xff9d322d;
        ResourceLocation skin=alt?ICE:RED;
        float pulse=(float)(.5-.5*Math.cos(Math.PI*time));
        double sweep=(time/3.6)%1;
        g.flush();g.pose().pushPose();
        try{
            g.pose().translate(x0,y0,410);g.pose().scale(k,k,1);
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1,1,1,1);
            plate(g,skin,0,54,0,108,swap);
            plate(g,skin,54,visible-76,110,60,swap);
            plate(g,skin,visible-22,22,172,44,swap);

            RenderSystem.setShaderColor(1,1,1,.32f+pulse*.64f);
            crop(g,skin,27,20,14,15,2,226,28,28);
            crop(g,skin,105+(int)(30*sweep),2,44,2,0,222,120,4);
            RenderSystem.setShaderColor(1,1,1,1);
            g.pose().translate(0,0,1);
            int beam=37+(int)((visible-62)*sweep);
            g.drawManaged(()->{
                for(int i=0;i<9;i++){
                    int a=(int)(220*(1-Math.abs(i-4)/5.)*(.5+.5*pulse));
                    int c=(accent&0xffffff)|(a<<24);
                    g.fill(3,beam+i,5,beam+i+1,c);
                    g.fill(WIDTH-5,beam+i,WIDTH-3,beam+i+1,c);
                }
            });
            g.fill(WIDTH-tag-15,15,WIDTH-15,29,0xff392922);
            g.fill(WIDTH-tag-15,15,WIDTH-13-tag,29,0xffffb349);
            label(g,f,rarity,WIDTH-tag-8,18,0xffffcf75,tag-10,1);
            label(g,f,title,62,15,0xffffd081,titleWidth,1.46f);
            stats(g,f,power);
            if(alt){
                gains.draw(g,f);
                interference(g,visible,swap);g.flush();return;
            }
            for(int i=0;i<Math.min(3,subtitle.size());i++){
                int sy=56+i*line;
                if(sy+line<=visible-18)
                    g.drawString(f,subtitle.get(i),18,sy,longName?0xffffd081:0xff96a6be,false);
            }
            int left=reveal.letters(),qy=quoteY;
            for(var seq:quote){
                if(left<=0)break;
                int length=glyphs(seq);
                var part=left>=length?seq:prefix(seq,left);
                g.drawString(f,part,18,qy,alt?0xffe7baff:0xffff9884,false);
                if(left<length){
                    int caret=18+f.width(part);
                    g.fill(caret,qy,caret+1,qy+8,accent);
                }
                left-=length;qy+=line;
            }
            if(reveal.body()<=0){g.flush();return;}
            boolean clip=visible<height;
            if(clip)g.enableScissor(x0,y0,x0+w,y0+(int)Math.ceil((visible-18)*k));
            try{
                RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
                for(int i=0;i<5;i++){
                    int n=i==1?64:18;
                    g.blit(ICONS[i],15,rows[i].y+7,18,18,0f,0f,n,n,n,n);
                }
                if(!chips.isEmpty()){
                    g.fill(13,detailsY-3,WIDTH-13,detailsY-2,dim);
                    label(g,f,t("runes"),16,detailsY,0xffc4abff,WIDTH-32,1f);
                    for(Chip chip:chips){
                        int x=chip.x,top=chip.y;
                        g.fill(x,top,x+chip.width,top+13,chip.curse?0xff3e1725:0xff201c37);
                        g.fill(x,top,x+1,top+13,chip.curse?0xffff5b62:0xffab83ff);
                        label(g,f,chip.text,x+5,top+2,chip.curse?0xffff969e:0xffd9c9ff,chip.width-10,1f);
                    }
                }
                for(int i=0;i<5;i++){
                    Row r=rows[i];int color=COLOR[i],top=r.y;
                    g.fill(13,top-3,WIDTH-13,top-2,0xff303542);
                    g.fill(13,top-3,35,top-2,color);
                    int keyWidth=Math.min(144,f.width(r.key));
                    label(g,f,r.title,42,top+1,0xffffffff,WIDTH-66-keyWidth,1.06f);
                    label(g,f,r.key,WIDTH-16-keyWidth,top+1,0xffaebbcf,keyWidth,1);
                    int cy=top+13;
                    for(var seq:r.lines){g.drawString(f,seq,42,cy,0xffd7dce7,false);cy+=line;}
                }
                g.fill(13,y-2,WIDTH-13,y-1,dim);
                label(g,f,t("charge")+"  "+RelayLore.meter(stack),16,y+4,0xffcdd8eb,141,1);
                String extra=t("more");
                int hint=Math.min(f.width(extra),105);
                label(g,f,extra,WIDTH-16-hint,y+4,0xff96a6be,hint,1);
                int filled=Math.round(252*RelayLore.fraction(stack));
                final int base=y;
                g.drawManaged(()->{
                    g.fill(16,base+17,268,base+22,0xff33394a);
                    if(filled>0){
                        g.fill(16,base+17,16+filled,base+22,accent);
                        g.fill(16,base+17,16+filled,base+18,0xffffdacd);
                        int cursor=(int)(sweep*filled);
                        if(time!=0)g.fill(16+cursor,base+17,16+Math.min(filled,cursor+2),base+22,0xffffffff);
                    }
                    for(int i=1;i<18;i++)g.fill(15+i*14,base+17,16+i*14,base+22,0xff0b0c16);
                });
                interference(g,visible,swap);g.flush();
            }finally{
                if(clip)g.disableScissor();
            }
        }finally{
            g.pose().popPose();
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.disableBlend();
        }
    }
}
