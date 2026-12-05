package chatutilities.core.pokemon;

import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.pokemon.stats.Stat;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.storage.ClientBox;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.client.storage.ClientParty;
import com.cobblemon.mod.common.item.PokemonItem;
import com.cobblemon.mod.common.pokemon.Gender;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.RenderablePokemon;
import com.cobblemon.mod.common.pokemon.Species;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads the player's own Pokémon from Cobblemon's client storage (the party always; the PC once
 * it has been opened, since only then the server sends it) and turns one into a {@link PokeCard}.
 * Everything that touches Cobblemon lives here.
 */
public final class PokeReader {
    private static final Stat[] ORDER = {Stats.HP, Stats.ATTACK, Stats.DEFENCE, Stats.SPECIAL_ATTACK,
            Stats.SPECIAL_DEFENCE, Stats.SPEED};
    private static final Map<String, ItemStack> ICONS = new HashMap<>();

    private PokeReader() {
    }

    /** One box of Pokémon: its name and the 30 slots (null when empty). */
    public record Box(String name, List<Pokemon> slots) {
    }

    /** The party, 6 slots (null when empty). */
    public static List<Pokemon> party() {
        List<Pokemon> out = new ArrayList<>();
        try {
            ClientParty party = CobblemonClient.INSTANCE.getStorage().getParty();
            out.addAll(party.getSlots());
        } catch (RuntimeException | LinkageError ignored) {
            // Cobblemon not ready yet
        }
        return out;
    }

    /** PC boxes the client knows; empty until the PC has been opened in this session. */
    public static List<Box> boxes() {
        List<Box> out = new ArrayList<>();
        try {
            for (ClientPC pc : CobblemonClient.INSTANCE.getStorage().getPcStores().values()) {
                int i = 1;
                for (ClientBox box : pc.getBoxes()) {
                    String name = box.getName() == null ? "" : box.getName().getString();
                    out.add(new Box(name.isBlank() ? "Caja " + i : name, new ArrayList<>(box.getSlots())));
                    i++;
                }
                if (!out.isEmpty()) {
                    break;
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
            // nothing known
        }
        return out;
    }

    public static PokeCard card(Pokemon p) {
        Species sp = p.getSpecies();
        int[] ivs = new int[6];
        int[] evs = new int[6];
        for (int i = 0; i < 6; i++) {
            Integer iv = p.getIvs().get(ORDER[i]);
            Integer ev = p.getEvs().get(ORDER[i]);
            ivs[i] = iv == null ? 0 : iv;
            evs[i] = ev == null ? 0 : ev;
        }
        List<String> moves = new ArrayList<>();
        List<String> moveIds = new ArrayList<>();
        for (Move m : p.getMoveSet().getMoves()) {
            if (m != null) {
                moves.add(m.getDisplayName().getString());
                moveIds.add(m.getName());
            }
        }
        int[] base = new int[6];
        int[] stats = new int[6];
        Map<Stat, Integer> bs = p.getForm().getBaseStats();
        int natPlus = -1;
        int natMinus = -1;
        for (int i = 0; i < 6; i++) {
            Integer b = bs.get(ORDER[i]);
            base[i] = b == null ? 0 : b;
            try {
                stats[i] = p.getStat(ORDER[i]);
            } catch (RuntimeException ignored) {
                // left at 0
            }
            if (ORDER[i].equals(p.getEffectiveNature().getIncreasedStat())) {
                natPlus = i;
            }
            if (ORDER[i].equals(p.getEffectiveNature().getDecreasedStat())) {
                natMinus = i;
            }
        }
        if (natPlus == natMinus) {
            natPlus = -1;
            natMinus = -1;
        }
        ItemStack held = p.getHeldItem$common();
        String item = held == null || held.isEmpty() ? "" : Registries.ITEM.getId(held.getItem()).toString();
        String nick = p.getNickname() == null ? "" : p.getNickname().getString();
        String gender = p.getGender() == Gender.MALE ? "M" : p.getGender() == Gender.FEMALE ? "F" : "";
        String ot = p.getOriginalTrainerName();
        Set<String> labels = sp.getLabels();
        boolean legendary = labels.contains("legendary") || labels.contains("mythical")
                || labels.contains("ultra_beast") || labels.contains("paradox");
        String tera = "";
        try {
            tera = p.getTeraType().getDisplayName().getString();
        } catch (RuntimeException ignored) {
            // no tera type
        }
        return new PokeCard(sp.getResourceIdentifier().toString(), sp.getTranslatedName().getString(), nick,
                p.getLevel(), p.getShiny(), gender, Text.translatable(p.getEffectiveNature().getDisplayName()).getString(),
                Text.translatable(p.getAbility().getDisplayName()).getString(), ivs, evs, moves, item, tera,
                ot == null ? "" : ot, p.getCaughtBall().getName().toString(), new ArrayList<>(p.getAspects()),
                p.getFriendship(), legendary, moveIds, base, stats, natPlus, natMinus, p.getAbility().getName(),
                scaleOf(p));
    }

    /** Size given by CobblemonSizeVariation (1 is normal). */
    private static float scaleOf(com.cobblemon.mod.common.pokemon.Pokemon p) {
        try {
            return p.getScaleModifier();
        } catch (RuntimeException | LinkageError e) {
            return 0f;
        }
    }

    private static Species species(PokeCard c) {
        Identifier id = Identifier.tryParse(c.species());
        return id == null ? null : PokemonSpecies.getByIdentifier(id);
    }

    /** Small icon of the Pokémon (Cobblemon's own sprite item), shiny and form included. */
    public static ItemStack icon(PokeCard c) {
        return icon(c.species(), c.aspects());
    }

    /** Same, from the species id and aspects only (trade board rows). */
    public static ItemStack icon(String species, java.util.List<String> aspects) {
        String key = species + "|" + String.join(",", aspects);
        ItemStack known = ICONS.get(key);
        if (known != null && !known.isEmpty()) {
            return known;
        }
        // Not cached while empty: the species may not be loaded yet.
        return ICONS.compute(key, (k, old) -> {
            try {
                Identifier id = Identifier.tryParse(species);
                Species sp = id == null ? null : PokemonSpecies.getByIdentifier(id);
                if (sp == null) {
                    return ItemStack.EMPTY;
                }
                return PokemonItem.from(sp, aspects.toArray(new String[0]), 1, new Vector4f(1f, 1f, 1f, 1f));
            } catch (RuntimeException | LinkageError e) {
                return ItemStack.EMPTY;
            }
        });
    }

    /** What Cobblemon needs to draw the 3D model, or null if the species is unknown here. */
    public static RenderablePokemon renderable(PokeCard c) {
        Species sp = species(c);
        if (sp == null) {
            return null;
        }
        return new RenderablePokemon(sp, new HashSet<>(c.aspects()), ItemStack.EMPTY);
    }

    /** What a move does, from this player's own Cobblemon; null when unknown. */
    public record MoveInfo(String type, int typeColor, String category, int power, int accuracy, int pp,
                           String description, int typeIcon, int categoryIcon) {
    }

    /** What an ability does, in this player's language; empty when unknown. */
    public static String abilityText(String id) {
        try {
            com.cobblemon.mod.common.api.abilities.AbilityTemplate t =
                    com.cobblemon.mod.common.api.abilities.Abilities.get(id);
            return t == null ? "" : Text.translatable(t.getDescription()).getString();
        } catch (RuntimeException | LinkageError e) {
            return "";
        }
    }

    public static MoveInfo move(String id) {
        try {
            com.cobblemon.mod.common.api.moves.MoveTemplate t = com.cobblemon.mod.common.api.moves.Moves.getByName(id);
            if (t == null) {
                return null;
            }
            return new MoveInfo(t.getElementalType().getDisplayName().getString(),
                    0xFF000000 | t.getElementalType().getHue(), t.getDamageCategory().getDisplayName().getString(),
                    (int) Math.round(t.getPower()), (int) Math.round(t.getAccuracy()), t.getPp(),
                    t.getDescription().getString(), t.getElementalType().getTextureXMultiplier(),
                    t.getDamageCategory().getTextureXMultiplier());
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    /** Item stack for an item id ("" or unknown gives empty). */
    public static ItemStack item(String id) {
        Identifier ident = id.isEmpty() ? null : Identifier.tryParse(id);
        return ident == null ? ItemStack.EMPTY : new ItemStack(Registries.ITEM.get(ident));
    }
}
