package chatutilities.mixin;

import chatutilities.hud.PartyHud;
import com.cobblemon.mod.common.client.gui.PartyOverlay;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Moves, scales, fades and turns Cobblemon's party bar (require = 0: a Cobblemon change only loses this).
 * The portraits are clipped with a scissor in screen coordinates, so that box is moved the same way.
 */
@Mixin(PartyOverlay.class)
public abstract class PartyOverlayMixin {
    @WrapMethod(method = "render", require = 0)
    private void chatutilities$place(DrawContext context, RenderTickCounter counter, Operation<Void> original) {
        long t0 = chatutilities.core.Perf.start();
        PartyHud.render(context, () -> original.call(context, counter));
        chatutilities.core.Perf.end(chatutilities.core.Perf.Part.PARTY, t0);
    }

    @WrapOperation(method = "render", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/DrawContext;enableScissor(IIII)V"))
    private void chatutilities$scissor(DrawContext context, int x1, int y1, int x2, int y2, Operation<Void> original) {
        int[] r = PartyHud.scissor(x1, y1, x2, y2);
        original.call(context, r[0], r[1], r[2], r[3]);
    }

    /** Row mode: a portrait of another slot would be clipped away; skip drawing its model. */
    @WrapOperation(method = "render", require = 0, at = @At(value = "INVOKE",
            target = "Lcom/cobblemon/mod/common/api/gui/GuiUtilsKt;drawPosablePortrait$default(Lnet/minecraft/util/Identifier;Lnet/minecraft/client/util/math/MatrixStack;FFZLcom/cobblemon/mod/common/client/render/models/blockbench/PosableState;FFFFFFZFFFFILjava/lang/Object;)V"))
    private void chatutilities$portrait(net.minecraft.util.Identifier id, net.minecraft.client.util.math.MatrixStack m,
                                        float a, float b, boolean c, com.cobblemon.mod.common.client.render.models.blockbench.PosableState st,
                                        float d, float e, float f, float g, float h, float i, boolean j,
                                        float k, float l, float n, float o, int mask, Object def, Operation<Void> original) {
        if (PartyHud.skipPortrait(m)) {
            return;
        }
        original.call(id, m, a, b, c, st, d, e, f, g, h, i, j, k, l, n, o, mask, def);
    }
}
