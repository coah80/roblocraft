package com.roblocraft.client.ui;

import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import com.roblocraft.ui.UiMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class SurvivalHud {
    public static final int BACKGROUND=0xFFE4ECF6,FOOD=0xFFDA8541,FOOD_LOW=0xFFFAEB00,FOOD_CRITICAL=0xFFFF1C00,ARMOR=0xFFA3A2A5,ABSORPTION=0xFFF5CD30,AIR=0xFF5A8EE9,POISON=0xFF4E9331,WITHER=0xFF352A27,FROZEN=0xFF98E2FF;
    private static final int WIDTH=156;
    private static long totemAt=-1;
    private static int lastFood=-1;
    private static boolean hungryArmed=true,starvingArmed=true;
    private static final List<Holder<MobEffect>> order=new ArrayList<>();
    private SurvivalHud(){}

    public static void tick(Minecraft mc){
        if(mc.player==null){lastFood=-1;return;}
        int food=mc.player.getFoodData().getFoodLevel();
        if(lastFood>=0){
            if(food<=6&&lastFood>6&&hungryArmed){hungryArmed=false;RobloxNotifications.post("Hungry","Eat something to regenerate",4);}
            if(food>10)hungryArmed=true;
            if(food<=0&&lastFood>0&&starvingArmed){starvingArmed=false;RobloxNotifications.post("Starving","You are taking damage",4);}
            if(food>6)starvingArmed=true;
        }
        lastFood=food;
    }
    public static void reset(){totemAt=-1;lastFood=-1;hungryArmed=true;starvingArmed=true;order.clear();}
    public static void totem(){totemAt=System.nanoTime();RobloxNotifications.post("Totem of Undying","Saved you from death",4);}
    public static boolean totemFlash(){return totemAt>0&&System.nanoTime()-totemAt<1_000_000_000L;}
    private static boolean blink(){return (System.nanoTime()/250_000_000L)%2==0;}

    public static int healthFill(LivingEntity player,double pct){
        if(totemFlash())return ABSORPTION;
        if(player.hasEffect(MobEffects.WITHER))return WITHER;
        if(player.hasEffect(MobEffects.POISON))return POISON;
        return 0xFF000000|UiMath.healthColor(pct);
    }
    public static int healthBackground(LivingEntity player){return player.getPercentFrozen()>0?FROZEN:BACKGROUND;}
    public static int foodColor(int food){return food<=6?FOOD_CRITICAL:food<=10?FOOD_LOW:FOOD;}

    /** The name block's bars: health with the absorption segment at y 27-30, then air, food and mount rows from y 31. Returns the y below the last row. */
    public static int bars(GuiGraphics g,LivingEntity player,int nx){
        int nr=nx+WIDTH;float max=player.getMaxHealth();
        double pct=max>0?Math.clamp(player.getHealth()/max,0,1):0;
        UiDraw.fill(g,nx,27,nr,30,healthBackground(player));
        int healthEnd=nx+round(WIDTH*pct);
        UiDraw.fill(g,nx,27,healthEnd,30,healthFill(player,pct));
        if(player.getAbsorptionAmount()>0&&max>0){int end=Math.min(nr,healthEnd+round(WIDTH*player.getAbsorptionAmount()/max));if(end>healthEnd)UiDraw.fill(g,healthEnd,27,end,30,ABSORPTION);}
        int y=31;
        if(player.getAirSupply()<player.getMaxAirSupply()){UiDraw.fill(g,nx,y,nr,y+2,BACKGROUND);UiDraw.fill(g,nx,y,nx+(int)(WIDTH*Math.clamp((double)player.getAirSupply()/player.getMaxAirSupply(),0,1)),y+2,AIR);y+=3;}
        int food=player instanceof net.minecraft.world.entity.player.Player p?p.getFoodData().getFoodLevel():20;
        if(food<20){UiDraw.fill(g,nx,y,nr,y+2,BACKGROUND);if(food>3||blink())UiDraw.fill(g,nx,y,nx+round(WIDTH*food/20.0),y+2,foodColor(food));y+=3;}
        if(player.getVehicle() instanceof LivingEntity mount&&mount.getMaxHealth()>0){double mp=Math.clamp(mount.getHealth()/mount.getMaxHealth(),0,1);UiDraw.fill(g,nx,y,nr,y+3,BACKGROUND);UiDraw.fill(g,nx,y,nx+round(WIDTH*mp),y+3,0xFF000000|UiMath.healthColor(mp));y+=4;}
        return y;
    }
    /** Shield glyph and armor value right-aligned on the name line; returns the width it used (0 when unarmored). */
    public static int armor(GuiGraphics g,LivingEntity player,int nr){
        int armor=player.getArmorValue();if(armor<=0)return 0;
        String value=Integer.toString(armor);int tw=UiDraw.width(value,14,true);
        UiDraw.flatText(g,value,nr-tw,0,tw,22,14,0xFFFFFFFF,true,XAlign.LEFT,YAlign.BOTTOM);
        shield(g,nr-tw-4-9,10,ARMOR);
        return tw+4+9+6;
    }
    private static void shield(GuiGraphics g,int x,int y,int color){
        UiDraw.fill(g,x,y,x+9,y+6,color);
        for(int row=0;row<4;row++)UiDraw.fill(g,x+1+row,y+6+row,x+8-row,y+7+row,color);
    }

    public static void effects(GuiGraphics g,LivingEntity player){
        var active=player.getActiveEffects();
        order.removeIf(effect->!player.hasEffect(effect));
        for(var instance:active)if(instance.showIcon()&&!order.contains(instance.getEffect()))order.add(instance.getEffect());
        if(order.isEmpty())return;
        int w=UiDraw.width(),h=UiDraw.height(),inset=CoreGui.inset(),base=inset+Math.round(.5f*(h-inset))+Math.round(.42f*(h-inset))-68-68*3;
        for(int i=0;i<order.size();i++){
            var instance=player.getEffect(order.get(i));if(instance==null)continue;
            int x=w-204,y=base-68*i;if(y<inset)break;
            UiDraw.fill(g,x,y,x+200,y+64,0x4D000000);
            potion(g,x+8,y+8,instance.getEffect().value().getColor());
            UiDraw.fittedFlat(g,title(instance),x+64,y+11,136,18,18,0xFFF7F7F7,true,XAlign.LEFT,YAlign.CENTER);
            UiDraw.wrappedFlat(g,instance.isInfiniteDuration()?"Does not wear off":"Wears off in "+clock(instance.getDuration()),x+64,y+33,136,28,14,0xFFEBEBEB,false,XAlign.LEFT,YAlign.TOP,2);
        }
    }
    private static String title(MobEffectInstance instance){String name=instance.getEffect().value().getDisplayName().getString();return instance.getAmplifier()>0?name+" "+Component.translatable("potion.potency."+instance.getAmplifier()).getString():name;}
    private static String clock(int ticks){int seconds=Math.max(0,ticks)/20;return seconds/60+":"+String.format("%02d",seconds%60);}
    private static void potion(GuiGraphics g,int x,int y,int color){
        var stack=new ItemStack(Items.POTION);
        stack.set(DataComponents.POTION_CONTENTS,new PotionContents(Optional.empty(),Optional.of(0xFF000000|color),List.of()));
        g.pose().pushPose();g.pose().translate(x,y,0);g.pose().scale(3,3,1);g.renderFakeItem(stack,0,0);g.pose().popPose();
    }
    private static int round(double v){return (int)Math.round(v);}
}
