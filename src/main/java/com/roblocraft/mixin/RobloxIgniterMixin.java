package com.roblocraft.mixin;

import com.roblocraft.fire.Firecraft;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin({TntBlock.class,CandleCakeBlock.class})
public abstract class RobloxIgniterMixin {
    @Redirect(method="useItemOn",at=@At(value="INVOKE",target="Lnet/minecraft/world/item/ItemStack;is(Lnet/minecraft/world/item/Item;)Z"))
    private boolean robloxIgniter(ItemStack stack,Item item) {
        return stack.is(item) || item==Items.FLINT_AND_STEEL && stack.is(Firecraft.FLINT);
    }
}
