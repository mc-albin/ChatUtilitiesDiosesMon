package chatutilities.mixin;

import chatutilities.core.config.ModConfig;
import chatutilities.core.friends.ModPresence;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tab list: players connected with the mod get its small icon at the end of their name. */
@Mixin(PlayerListHud.class)
public abstract class PlayerListHudMixin {
    @Inject(method = "getPlayerName", at = @At("RETURN"), cancellable = true)
    private void chatutilities$modIcon(PlayerListEntry entry, CallbackInfoReturnable<Text> cir) {
        if (ModConfig.get().modIconTab && entry != null && entry.getProfile() != null && cir.getReturnValue() != null
                && ModPresence.has(entry.getProfile().getName())) {
            cir.setReturnValue(ModPresence.withMark(cir.getReturnValue()));
        }
    }
}
