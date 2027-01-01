package dev.streamutils;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.serialization.JsonOps;
import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

public class StreamUtils implements ClientModInitializer {
    private final Raffle raffle = new Raffle();
    private final Twitch twitch = new Twitch(this::info, this::onChat);
    private final Spotify spotify = new Spotify();
    private final Deque<String> knockouts = new ArrayDeque<>();
    private int ticks;

    private interface Job { void run() throws Exception; }

    private void background(Job job) {
        Thread t = new Thread(() -> {
            try { job.run(); } catch (Exception e) { info("Error: " + e.getMessage()); }
        }, "streamutils");
        t.setDaemon(true);
        t.start();
    }

    private void show(Component c) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> { if (mc.player != null) mc.player.displayClientMessage(c, false); });
    }

    private void info(String s) { show(Component.literal("[Stream] " + s)); }

    /** The player's skin face followed by their name. */
    private Component head(String name) {
        JsonObject player = new JsonObject();
        player.addProperty("name", name);
        JsonObject face = new JsonObject();
        face.add("player", player);
        JsonObject label = new JsonObject();
        label.addProperty("text", " " + name);
        JsonArray parts = new JsonArray();
        parts.add(face);
        parts.add(label);
        return ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, parts)
                .result().orElse(Component.literal(name));
    }

    private void onChat(String user, String text) {
        String[] p = text.split("\\s+");
        if (p[0].equalsIgnoreCase("!join") && p.length > 1) {
            if (raffle.join(user, p[1])) show(Component.literal("[Joined] ").append(head(p[1])));
        } else if (p[0].equalsIgnoreCase("!bid") && p.length > 1) {
            try {
                if (raffle.bid(user, Long.parseLong(p[1]))) info(user + " bids " + p[1]);
            } catch (NumberFormatException ignored) { }
        } else if (p[0].equalsIgnoreCase("!song")) {
            background(() -> twitch.say(spotify.nowPlaying()));
        }
    }

    /** Last one standing: one player is knocked out every 2 seconds. */
    private void tick(Minecraft mc) {
        if (knockouts.isEmpty() || mc.player == null || ++ticks < 40) return;
        ticks = 0;
        String name = knockouts.poll();
        boolean winner = knockouts.isEmpty();
        mc.gui.setTimes(5, winner ? 100 : 30, 5);
        mc.gui.setSubtitle(Component.literal(winner ? "WINNER!" : "is out (" + knockouts.size() + " left)"));
        mc.gui.setTitle(head(name));
        if (winner) twitch.say(name + " wins the giveaway!");
    }

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(literal("stream")
            .then(literal("login").then(argument("clientId", StringArgumentType.word()).executes(c -> {
                String id = StringArgumentType.getString(c, "clientId");
                background(() -> twitch.login(id));
                return 1;
            })))
            .then(literal("giveaway")
                .then(literal("open").executes(c -> {
                    knockouts.clear();
                    raffle.open();
                    twitch.say("Giveaway open! Type !join YourMinecraftName");
                    info("Giveaway open");
                    return 1;
                }))
                .then(literal("list").executes(c -> {
                    raffle.names().forEach(n -> show(head(n)));
                    info(raffle.names().size() + " entered");
                    return 1;
                }))
                .then(literal("draw").executes(c -> {
                    if (!raffle.isOpen() || raffle.names().isEmpty()) { info("No entries to draw"); return 0; }
                    knockouts.addAll(raffle.draw());
                    ticks = 0;
                    twitch.say("Entries closed. The game is starting!");
                    return 1;
                }))
                .then(literal("cancel").executes(c -> {
                    knockouts.clear();
                    raffle.cancel();
                    info("Giveaway cancelled");
                    return 1;
                })))
            .then(literal("auction")
                .then(literal("start").then(argument("item", StringArgumentType.greedyString()).executes(c -> {
                    String item = StringArgumentType.getString(c, "item");
                    raffle.startAuction(item);
                    twitch.say("Auction for " + item + "! Type !bid amount");
                    info("Auction started");
                    return 1;
                })))
                .then(literal("end").executes(c -> {
                    String result = raffle.endAuction();
                    if (result == null) { info("No auction running"); return 0; }
                    twitch.say(result);
                    info(result);
                    return 1;
                })))
            .then(literal("spotify")
                .then(literal("login").then(argument("clientId", StringArgumentType.word()).executes(c -> {
                    String id = StringArgumentType.getString(c, "clientId");
                    background(() -> {
                        spotify.login(id, url -> net.minecraft.util.Util.getPlatform().openUri(url));
                        info("Spotify connected");
                    });
                    return 1;
                })))
                .then(literal("play").executes(c -> { background(() -> spotify.control("play")); return 1; }))
                .then(literal("pause").executes(c -> { background(() -> spotify.control("pause")); return 1; }))
                .then(literal("next").executes(c -> { background(() -> spotify.control("next")); return 1; }))
                .then(literal("now").executes(c -> { background(() -> info(spotify.nowPlaying())); return 1; })))));
    }
}
