package chatutilities.mixin;

import chatutilities.core.config.ModConfig;
import net.minecraft.client.gui.hud.ChatHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hides Minecraft's own chat messages while "Chat de Minecraft" is turned off in the mod, also
 * when the chat is opened with T: only the typing box is shown. Messages keep arriving (the mod
 * reads them and shows them in its panel).
 *
 * <p>The chat still runs its whole render method, it just has zero visible lines. Cancelling the
 * render at its start skipped other mods' code inside that method (Noxesium wraps it), which left
 * the drawing state unbalanced and broke later HUD drawing, such as Cobblemon Battle Extras.
 */
@Mixin(ChatHud.class)
public abstract class ChatHudMixin {
    @Inject(method = "getVisibleLineCount", at = @At("HEAD"), cancellable = true)
    private void chatutilities$noLinesWhenOff(CallbackInfoReturnable<Integer> cir) {
        if (ModConfig.get().hideVanillaChat) {
            cir.setReturnValue(0);
        }
    }
}
