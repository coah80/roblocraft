package com.roblocraft.f3x;

public final class BuildingToolItem extends net.minecraft.world.item.Item {
    public BuildingToolItem() { super(new Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC)); }
    @Override public void appendHoverText(net.minecraft.world.item.ItemStack stack, TooltipContext context, java.util.List<net.minecraft.network.chat.Component> lines, net.minecraft.world.item.TooltipFlag flag) {
        lines.add(net.minecraft.network.chat.Component.literal("Creative / admin tool").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
