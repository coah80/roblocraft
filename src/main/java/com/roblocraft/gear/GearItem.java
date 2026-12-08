package com.roblocraft.gear;

import com.roblocraft.RobloxServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

public final class GearItem extends Item {
    private static final int EAT_TICKS = 32;
    public final GearKind kind;
    public GearItem(GearKind kind){super(new Properties().stacksTo(1).rarity(kind.buildTool()?net.minecraft.world.item.Rarity.EPIC:net.minecraft.world.item.Rarity.COMMON));this.kind=kind;}
    @Override public void onCraftedBy(ItemStack stack,Level level,Player player){GearServer.ensureInstance(stack);}
    @Override public void appendHoverText(net.minecraft.world.item.ItemStack stack, TooltipContext context, java.util.List<net.minecraft.network.chat.Component> lines, net.minecraft.world.item.TooltipFlag flag) {
        if(kind.buildTool()) lines.add(net.minecraft.network.chat.Component.literal("Creative / admin tool").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
    public boolean edible(){
        var behavior=GearBehaviors.get(kind);
        return behavior instanceof com.roblocraft.gear.impl.FoodBehavior||behavior instanceof com.roblocraft.gear.impl.ConsumableDrinkGear;
    }
    public boolean drinkable(){
        var behavior=GearBehaviors.get(kind);
        return behavior instanceof com.roblocraft.gear.impl.ConsumableDrinkGear&&kind!=GearKind.PIZZA||kind==GearKind.CHOCOLATE_MILK||kind==GearKind.HOT_CHOCOLATE;
    }
    public boolean eatenVanilla(Player player){return edible()&&!RobloxServer.enabled(player);}
    public boolean sword(){return kind==GearKind.SWORD||com.roblocraft.gear.impl.ClassicSwordGear.family(kind);}
    public boolean vanillaUse(Player player){return eatenVanilla(player)||sword()&&!RobloxServer.enabled(player);}
    public boolean rightClickActivates(Player player){return !RobloxServer.enabled(player)&&!vanillaUse(player)&&!GearHands.passive(kind);}
    public boolean leftClickActivates(Player player){return RobloxServer.enabled(player)||sword();}
    @Override public UseAnim getUseAnimation(ItemStack stack){return !edible()?UseAnim.NONE:drinkable()?UseAnim.DRINK:UseAnim.EAT;}
    @Override public int getUseDuration(ItemStack stack,LivingEntity entity){return edible()?EAT_TICKS:0;}
    @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand){
        ItemStack stack=player.getItemInHand(hand);
        if(player.isSpectator())return InteractionResultHolder.pass(stack);
        if(rightClickActivates(player)){
            if(level.isClientSide&&!com.roblocraft.client.gear.GearClient.useHeld(net.minecraft.client.Minecraft.getInstance().options.keyUse))com.roblocraft.client.gear.GearClient.click(net.minecraft.client.Minecraft.getInstance().options.keyUse,hand);
            return InteractionResultHolder.success(stack);
        }
        if(!eatenVanilla(player))return InteractionResultHolder.pass(stack);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }
    @Override public ItemStack finishUsingItem(ItemStack stack,Level level,LivingEntity entity){
        if(!level.isClientSide&&entity instanceof ServerPlayer player&&eatenVanilla(player))GearServer.eaten(player,stack);
        return stack;
    }
}
