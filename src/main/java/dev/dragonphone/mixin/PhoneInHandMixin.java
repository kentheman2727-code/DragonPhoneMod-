package dev.dragonphone.mixin;

import dev.dragonphone.Held;
import dev.dragonphone.PhoneClient;
import dev.dragonphone.PhoneMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Players who have their phone out are drawn holding it, so everyone can see it in their hand. */
@Mixin(AvatarRenderer.class)
public class PhoneInHandMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"))
    private void dragonphone$holdPhone(Avatar avatar, AvatarRenderState state, float partialTick, CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        boolean me = avatar == client.player;
        // on a call, both people are drawn holding their phone, even when it is not out in the hand
        boolean onCall = PhoneClient.callState == PhoneClient.CallState.ACTIVE;
        boolean other = onCall && avatar.getScoreboardName().equalsIgnoreCase(PhoneClient.callWith);
        boolean holding = me ? Held.out || onCall : PhoneClient.PHONES_OUT.contains(avatar.getUUID()) || other;
        if (!holding) return;

        ItemStack phone = new ItemStack(PhoneMod.PHONE);
        if (state.mainArm == HumanoidArm.RIGHT) {
            state.rightHandItemStack = phone;
            state.rightArmPose = HumanoidModel.ArmPose.ITEM;
            client.getItemModelResolver().updateForLiving(state.rightHandItemState, phone, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, avatar);
        } else {
            state.leftHandItemStack = phone;
            state.leftArmPose = HumanoidModel.ArmPose.ITEM;
            client.getItemModelResolver().updateForLiving(state.leftHandItemState, phone, ItemDisplayContext.THIRD_PERSON_LEFT_HAND, avatar);
        }
    }
}
