package chatutilities.mixin;

import com.cobblemon.mod.common.client.gui.summary.widgets.ModelWidget;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.DrawContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Cobblemon's 3D model box clips with a scissor in plain screen coordinates. Inside a screen
 * drawn smaller (the profile at big GUI scales) the box is moved by the current matrix, so the
 * clip follows the model instead of cutting it away. With no scaling nothing changes.
 */
@Mixin(ModelWidget.class)
public abstract class ModelWidgetMixin {
    @WrapOperation(method = "renderWidget", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/DrawContext;enableScissor(IIII)V"))
    private void chatutilities$scissor(DrawContext c, int x1, int y1, int x2, int y2, Operation<Void> original) {
        var m = c.getMatrices().peek().getPositionMatrix();
        float sx = m.m00();
        float sy = m.m11();
        float tx = m.m30();
        float ty = m.m31();
        original.call(c, Math.round(tx + x1 * sx), Math.round(ty + y1 * sy), Math.round(tx + x2 * sx), Math.round(ty + y2 * sy));
    }
}
