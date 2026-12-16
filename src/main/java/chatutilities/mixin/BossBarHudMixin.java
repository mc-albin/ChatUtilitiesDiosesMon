package chatutilities.mixin;

import chatutilities.core.legend.LegendBar;
import net.minecraft.client.gui.hud.BossBarHud;
import net.minecraft.client.gui.hud.ClientBossBar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Collection;
import java.util.Map;

/**
 * The server's legendary boss bar ("Zapdos | 04:40") is hidden while the mod's own legendary card
 * shows the same countdown. Other boss bars stay. (require = 0: a change in Minecraft only loses this.)
 */
@Mixin(BossBarHud.class)
public abstract class BossBarHudMixin {
    @Redirect(method = "render", require = 0,
            at = @At(value = "INVOKE", target = "Ljava/util/Map;values()Ljava/util/Collection;"))
    private Collection<ClientBossBar> chatutilities$hideLegend(Map<java.util.UUID, ClientBossBar> bars) {
        Collection<ClientBossBar> all = bars.values();
        if (!LegendBar.hideServerBar()) {
            return all;
        }
        java.util.List<ClientBossBar> out = new java.util.ArrayList<>(all.size());
        for (ClientBossBar b : all) {
            if (!LegendBar.isLegend(b)) {
                out.add(b);
            } else {
                LegendBar.hidden(b);
            }
        }
        return out;
    }
}
