package net.kalob.Shoppery;

import java.util.Locale;

/**
 * What customers pay with. Every price is a whole number of one of these, and
 * the items land in the shop's register. {@link #points} is only used to compare
 * values (to guess default prices and to notice when something is overpriced).
 */
public enum Resource {
    COPPER("copper", "COPPER_INGOT", "Copper", "<color:#e07a4a>", 1),
    IRON("iron", "IRON_INGOT", "Iron", "<color:#d8d8d8>", 4),
    GOLD("gold", "GOLD_INGOT", "Gold", "<color:#f5c542>", 8),
    EMERALD("emerald", "EMERALD", "Emerald", "<color:#3ddc84>", 12),
    DIAMOND("diamond", "DIAMOND", "Diamond", "<color:#5ee7e7>", 60),
    NETHERITE("netherite", "NETHERITE_INGOT", "Netherite", "<color:#8a6f7a>", 480);

    private final String key;
    private final String material;
    private final String label;
    private final String color;
    private final int points;

    Resource(String key, String material, String label, String color, int points) {
        this.key = key;
        this.material = material;
        this.label = label;
        this.color = color;
        this.points = points;
    }

    /** Lowercase name used in commands and files: "iron". */
    public String key() { return key; }

    /** The item a customer hands over: "IRON_INGOT". */
    public String material() { return material; }

    public String label() { return label; }

    /** MiniMessage colour tag for chat. */
    public String color() { return color; }

    /** Relative value: 1 copper = 1 point. */
    public int points() { return points; }

    /** Accepts "iron", "Iron", "iron_ingot", "ingots of iron"... returns null if nothing matches. */
    public static Resource parse(String text) {
        if (text == null) return null;
        String t = text.trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) return null;
        for (Resource r : values()) {
            if (t.equals(r.key) || t.equals(r.key + "s") || t.equals(r.material.toLowerCase(Locale.ROOT))
                    || t.equals(r.material.toLowerCase(Locale.ROOT) + "s")) {
                return r;
            }
        }
        for (Resource r : values()) {
            if (t.startsWith(r.key)) return r;
        }
        return null;
    }
}
