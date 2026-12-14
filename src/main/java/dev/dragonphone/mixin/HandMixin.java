package dev.dragonphone.mixin;

import dev.dragonphone.Held;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** While the phone is out, your real main hand is drawn empty so it can hold the phone. */
@Mixin(ItemInHandRenderer.class)
public class HandMixin {
    @ModifyVariable(method = "submitArmWithItem", at = @At("HEAD"), argsOnly = true)
    private ItemStack dragonphone$emptyHand(ItemStack item, net.minecraft.client.player.AbstractClientPlayer player,
            float partialTick, float pitch, InteractionHand hand) {
        return Held.out && hand == InteractionHand.MAIN_HAND ? ItemStack.EMPTY : item;
    }
}
