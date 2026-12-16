package chatutilities.mixin;

import chatutilities.hud.PartyHud;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Cobblemon hides its party bar under any screen but the chat; the panel is let through too. */
@Mixin(value = com.cobblemon.mod.common.client.gui.PartyOverlay.Companion.class, remap = false)
public abstract class PartyOverlayCompanionMixin {
    @Inject(method = "canRender", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void chatutilities$overPanel(CallbackInfoReturnable<Boolean> cir) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.currentScreen != null && PartyHud.showOver(mc.currentScreen)) {
            cir.setReturnValue(true);
        }
    }
}
