package chatutilities.mixin;

import chatutilities.core.config.ModConfig;
import chatutilities.core.friends.ModPresence;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Servers that draw the name tag with a text display riding the player (like DiosesMon's, with
 * the rank badge and pins): the mod's icon goes at the end of the line that holds the name.
 */
@Mixin(net.minecraft.entity.decoration.DisplayEntity.TextDisplayEntity.class)
public abstract class TextDisplayMixin {
    @Shadow
    private net.minecraft.entity.decoration.DisplayEntity.TextDisplayEntity.TextLines textLines;
    @Shadow
    private net.minecraft.entity.decoration.DisplayEntity.TextDisplayEntity.Data data;

    @Shadow
    private net.minecraft.entity.decoration.DisplayEntity.TextDisplayEntity.Data copyData() {
        throw new AssertionError();
    }

    @Unique
    private boolean chatutilities$marked;

    /** The player this display rides on (directly or through one or two other entities). */
    @Unique
    private PlayerEntity chatutilities$owner() {
        Entity e = ((Entity) (Object) this).getVehicle();
        for (int i = 0; i < 3 && e != null; i++) {
            if (e instanceof PlayerEntity p) {
                return p;
            }
            e = e.getVehicle();
        }
        return null;
    }

    @Unique
    private boolean chatutilities$wants() {
        if (!ModConfig.get().modIconHead) {
            return false;
        }
        PlayerEntity p = chatutilities$owner();
        return p != null && ModPresence.has(p.getGameProfile().getName());
    }

    @Inject(method = "getText", at = @At("RETURN"), cancellable = true)
    private void chatutilities$modIcon(CallbackInfoReturnable<Text> cir) {
        Text t = cir.getReturnValue();
        if (t == null || !chatutilities$wants()) {
            return;
        }
        PlayerEntity p = chatutilities$owner();
        if (p != null && t.getString().contains(p.getGameProfile().getName())) {
            cir.setReturnValue(ModPresence.withMark(t));
        }
    }

    /** Rebuilds the cached text when the icon comes or goes. */
    @Inject(method = "splitLines", at = @At("HEAD"))
    private void chatutilities$refresh(CallbackInfoReturnable<?> cir) {
        boolean want = chatutilities$wants();
        if (want != chatutilities$marked) {
            chatutilities$marked = want;
            data = copyData();
            textLines = null;
        }
    }
}
