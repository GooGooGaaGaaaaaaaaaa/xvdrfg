package dev.streamutils;

import java.util.*;

/** Giveaway and auction state. No Minecraft code here. */
public class Raffle {
    private final Map<String, String> entries = new LinkedHashMap<>(); // twitch user -> MC name
    private final Random random = new Random();
    private boolean open;
    private String item, bidder;
    private long bid;

    public synchronized void open() { entries.clear(); open = true; }
    public synchronized void cancel() { entries.clear(); open = false; }
    public synchronized boolean isOpen() { return open; }
    public synchronized List<String> names() { return new ArrayList<>(entries.values()); }

    /** One entry per Twitch user and per Minecraft name. */
    public synchronized boolean join(String user, String mcName) {
        if (!open || !mcName.matches("[A-Za-z0-9_]{3,16}")) return false;
        if (entries.containsKey(user) || entries.values().stream().anyMatch(mcName::equalsIgnoreCase)) return false;
        entries.put(user, mcName);
        return true;
    }

    /** Closes entries and returns a random knockout order; the last name wins. */
    public synchronized List<String> draw() {
        open = false;
        List<String> order = names();
        Collections.shuffle(order, random);
        entries.clear();
        return order;
    }

    public synchronized void startAuction(String what) { item = what; bidder = null; bid = 0; }
    public synchronized boolean bid(String user, long amount) {
        if (item == null || amount <= bid) return false;
        bid = amount;
        bidder = user;
        return true;
    }
    public synchronized String endAuction() {
        if (item == null) return null;
        String result = bidder == null ? "No bids for " + item : bidder + " won " + item + " with " + bid;
        item = null;
        return result;
    }
}
