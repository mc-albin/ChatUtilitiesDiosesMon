package chatutilities.ui;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.CustomModelDataComponent;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

/**
 * Icons shared by the HUD and the panel. The eggs are the DiosesMon resource pack's own guardería
 * sprites ({@code minecraft:paper} with custom model data 13 "huevo en proceso" and 12 "huevo
 * listo", both animated); without that pack they show as paper.
 */
public final class Icons {
    private static ItemStack pasture;

    private Icons() {
    }

    private static ItemStack paper(int model) {
        ItemStack s = new ItemStack(Items.PAPER);
        s.set(DataComponentTypes.CUSTOM_MODEL_DATA, new CustomModelDataComponent(model));
        return s;
    }

    /** Egg still breeding (animated). */
    public static ItemStack eggBreeding() {
        return paper(13);
    }

    /** Egg ready to collect (animated). */
    public static ItemStack eggReady() {
        return paper(12);
    }

    /** Cobblemon's pasture block, the breeding icon (grass block without Cobblemon). */
    public static ItemStack pasture() {
        if (pasture == null) {
            Item item = Registries.ITEM.get(Identifier.of("cobblemon", "pasture"));
            pasture = new ItemStack(item == Items.AIR ? Items.GRASS_BLOCK : item);
        }
        return pasture;
    }
}
