package chatutilities.mixin;

import chatutilities.core.config.ModConfig;
import chatutilities.core.friends.ModPresence;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The name above a player (when the server uses the normal one): the mod's icon at its end. */
@Mixin(PlayerEntityRenderer.class)
public abstract class PlayerLabelMixin {
    @ModifyVariable(method = "renderLabelIfPresent(Lnet/minecraft/client/network/AbstractClientPlayerEntity;Lnet/minecraft/text/Text;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;IF)V",
            at = @At("HEAD"), argsOnly = true)
    private Text chatutilities$modIcon(Text text, AbstractClientPlayerEntity player) {
        if (text != null && ModConfig.get().modIconHead && ModPresence.has(player.getGameProfile().getName())) {
            return ModPresence.withMark(text);
        }
        return text;
    }
}
