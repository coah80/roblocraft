package com.roblocraft.mixin;

import com.roblocraft.roblox.UsernameState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
public abstract class UsernamePlayerMixin implements UsernameState {
    @Unique private String roblocraft$username = "";
    @Unique private long roblocraft$userId;
    @Unique private int roblocraft$rig;
    @Unique private float roblocraft$height;
    @Unique private long roblocraft$outfit;
    @Unique private long roblocraft$nextOutfit;

    public String robloxUsername() { return roblocraft$username; }
    public long robloxUserId() { return roblocraft$userId; }
    public void robloxUsername(String username, long userId) {
        roblocraft$username = UsernameState.valid(username) ? username : "";
        roblocraft$userId = roblocraft$username.isEmpty() ? 0 : Math.max(0, userId);
    }

    public int robloxRig() { return roblocraft$rig; }
    public float robloxHeight() { return roblocraft$height; }
    public void robloxRig(int rig, float height) {
        roblocraft$rig = rig == 1 ? 1 : 0;
        roblocraft$height = roblocraft$rig == 1 && Float.isFinite(height) ? Math.clamp(height, 2.5f, 12f) : 0;
    }

    public long robloxOutfit() { return roblocraft$outfit; }
    public long robloxNextOutfit() { return roblocraft$nextOutfit; }
    public void robloxOutfit(long worn, long next) {
        roblocraft$outfit = Math.max(0, worn);
        roblocraft$nextOutfit = Math.max(0, next);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void readUsername(CompoundTag tag, CallbackInfo ci) {
        robloxUsername(tag.getString("RoblocraftUsername"), tag.getLong("RoblocraftUserId"));
        robloxRig(tag.getInt("RoblocraftRig"), tag.getFloat("RoblocraftHeight"));
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void saveUsername(CompoundTag tag, CallbackInfo ci) {
        tag.putString("RoblocraftUsername", roblocraft$username);
        tag.putLong("RoblocraftUserId", roblocraft$userId);
        tag.putInt("RoblocraftRig", roblocraft$rig);
        tag.putFloat("RoblocraftHeight", roblocraft$height);
    }
}
