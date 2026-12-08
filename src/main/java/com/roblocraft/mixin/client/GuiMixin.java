package com.roblocraft.mixin.client;

import com.roblocraft.client.ui.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public abstract class GuiMixin {
    @Inject(method={"renderCrosshair","renderHotbarAndDecorations","renderExperienceLevel","renderChat","renderTabList"},at=@At("HEAD"),cancellable=true)
    private void robloxHideHud(CallbackInfo ci){if(CoreGui.active())ci.cancel();}
    @Inject(method="renderEffects",at=@At("HEAD"),cancellable=true)
    private void robloxHideEffects(GuiGraphics g,DeltaTracker d,CallbackInfo ci){if(CoreGui.active())ci.cancel();}
    @Inject(method="renderOverlayMessage",at=@At("HEAD"))
    private void robloxActionStart(GuiGraphics g,DeltaTracker d,CallbackInfo ci){if(CoreGui.active()){g.pose().pushPose();g.pose().translate(0,68-85*UiConfig.scale()/net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScale(),0);}}
    @Redirect(method="renderPlayerHealth",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/player/Player;getHealth()F"))
    private float robloxHeartHealth(net.minecraft.world.entity.player.Player player){return player.getHealth()/com.roblocraft.RobloxHealth.hudScale(player);}
    @Redirect(method="renderPlayerHealth",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/player/Player;getAttributeValue(Lnet/minecraft/core/Holder;)D"))
    private double robloxHeartMax(net.minecraft.world.entity.player.Player player,net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute){double value=player.getAttributeValue(attribute);return attribute==net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH?value/com.roblocraft.RobloxHealth.hudScale(player):value;}
    @Inject(method="renderOverlayMessage",at=@At("RETURN"))
    private void robloxActionEnd(GuiGraphics g,DeltaTracker d,CallbackInfo ci){if(CoreGui.active())g.pose().popPose();}
}
