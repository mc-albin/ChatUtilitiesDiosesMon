package chatutilities.ui;

import chatutilities.core.ChatText;
import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.commands.ServerCommands;
import chatutilities.core.friends.FriendsService;
import chatutilities.core.tp.TeleportTracker;

import java.util.function.BiConsumer;

/**
 * Actions on a player shared by every section (name menu, Raids, Amigos, TP): TPA / TPAHERE,
 * cancelling your own request, raid invite and friend request. {@code status} shows the result.
 */
public final class PlayerActions {
    private PlayerActions() {
    }

    private static boolean valid(String name, BiConsumer<String, Integer> status) {
        if (!ChatText.validName(name)) {
            status.accept("Nombre de jugador no válido.", Theme.WARN);
            return false;
        }
        if (name.equalsIgnoreCase(ChatUtilitiesCore.self())) {
            status.accept("Ese eres tú.", Theme.WARN);
            return false;
        }
        return true;
    }

    /** Your own TP request to this player that is still waiting for an answer, or null. */
    public static TeleportTracker.Request openTp(String name) {
        return ChatUtilitiesCore.TELEPORTS.openOutgoing(name);
    }

    /** {@code /tpa name} or, with {@code here}, {@code /tpahere name}. */
    public static void tp(String name, boolean here, BiConsumer<String, Integer> status) {
        String base = here ? "tpahere" : "tpa";
        if (!valid(name, status)) {
            return;
        }
        if (!ServerCommands.usable(base)) {
            status.accept("El servidor no ofrece " + (here ? "TPAHERE" : "TPA") + " aquí.", Theme.DANGER);
            return;
        }
        ServerCommands.send(base + " " + name);
        status.accept((here ? "TPAHERE" : "TPA") + " enviado a " + name + ".", Theme.SUCCESS);
    }

    /** The newest incoming TP request still waiting for an answer, or null. */
    public static TeleportTracker.Request newestIncoming() {
        java.util.List<TeleportTracker.Request> p = ChatUtilitiesCore.TELEPORTS.pending();
        return p.isEmpty() ? null : p.get(p.size() - 1);
    }

    /** Accepts the newest incoming TP request (the quick button, the wheel and its key). */
    public static void acceptNewestTp(BiConsumer<String, Integer> status) {
        TeleportTracker.Request r = newestIncoming();
        if (r == null) {
            status.accept("No tienes solicitudes de TP.", Theme.MUTED);
            return;
        }
        if (ServerCommands.send("tpaccept " + r.nick())) {
            ChatUtilitiesCore.TELEPORTS.mark(r.id(), TeleportTracker.State.ACCEPTED);
            status.accept("Aceptaste el TP de " + r.nick() + ".", Theme.SUCCESS);
        } else {
            status.accept("Sin conexión con el servidor.", Theme.DANGER);
        }
    }

    /** Cancels your waiting TP request to this player ({@code /tpcancel}). */
    public static void cancelTp(String name, BiConsumer<String, Integer> status) {
        ChatUtilitiesCore.TELEPORTS.cancelOutgoing(name, System.currentTimeMillis());
        if (ServerCommands.send("tpcancel")) {
            status.accept("Solicitud de TP a " + name + " cancelada.", Theme.MUTED);
        } else {
            status.accept("Sin conexión con el servidor.", Theme.DANGER);
        }
    }

    /** TPA, or cancel when a request to this player is already waiting. */
    public static void tpOrCancel(String name, BiConsumer<String, Integer> status) {
        if (openTp(name) != null) {
            cancelTp(name, status);
        } else {
            tp(name, false, status);
        }
    }

    /** {@code /raids invite name}. */
    public static void raidInvite(String name, BiConsumer<String, Integer> status) {
        if (!valid(name, status)) {
            return;
        }
        if (!ServerCommands.usable("raids")) {
            status.accept("Las raids no est\u00e1n disponibles aqu\u00ed.", Theme.DANGER);
            return;
        }
        if (!chatutilities.core.raids.RaidParty.canInvite()) {
            status.accept("Solo el l\u00edder de una sala de raid puede invitar.", Theme.WARN);
            return;
        }
        ServerCommands.send("raids invite " + name);
        chatutilities.core.raids.RaidParty.dropRequest(name);
        status.accept("Invitación de raid enviada a " + name + ".", Theme.SUCCESS);
    }

    /** Friend request by name through the friends server. */
    public static void addFriend(String name, BiConsumer<String, Integer> status) {
        if (!valid(name, status)) {
            return;
        }
        if (FriendsService.isFriend(name)) {
            status.accept(name + " ya es tu amigo.", Theme.MUTED);
        } else if (FriendsService.status() != FriendsService.Status.ONLINE) {
            status.accept("Amigos no está conectado. Mira la sección Amigos.", Theme.WARN);
        } else if (FriendsService.add(name)) {
            status.accept("Enviando solicitud de amistad a " + name + "…", Theme.SUCCESS);
        }
    }
}
