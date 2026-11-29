package net.kalob.Shoppery;

import java.util.Map;

/**
 * Guesses what things are worth so every item gets a sensible price tag without
 * any setup, and decides how keen customers are to buy something.
 * Works on plain material names so it can be unit tested without a server.
 */
public final class Pricing {

    private Pricing() {}

    /** Things worth calling out by name (points: 1 copper = 1). */
    private static final Map<String, Integer> KNOWN = Map.ofEntries(
            Map.entry("ENCHANTED_GOLDEN_APPLE", 1500),
            Map.entry("GOLDEN_APPLE", 90),
            Map.entry("GOLDEN_CARROT", 16),
            Map.entry("GLISTERING_MELON_SLICE", 14),
            Map.entry("CAKE", 24),
            Map.entry("PUMPKIN_PIE", 8),
            Map.entry("COOKIE", 2),
            Map.entry("ELYTRA", 2400),
            Map.entry("TOTEM_OF_UNDYING", 600),
            Map.entry("HEART_OF_THE_SEA", 480),
            Map.entry("TRIDENT", 480),
            Map.entry("NETHER_STAR", 1800),
            Map.entry("BEACON", 2000),
            Map.entry("DRAGON_EGG", 5000),
            Map.entry("DRAGON_HEAD", 900),
            Map.entry("SHULKER_SHELL", 120),
            Map.entry("SHULKER_BOX", 300),
            Map.entry("NAUTILUS_SHELL", 60),
            Map.entry("NAME_TAG", 60),
            Map.entry("SADDLE", 48),
            Map.entry("ENCHANTED_BOOK", 60),
            Map.entry("BOOK", 6),
            Map.entry("BOOKSHELF", 24),
            Map.entry("EXPERIENCE_BOTTLE", 12),
            Map.entry("LEAD", 10),
            Map.entry("BOW", 12),
            Map.entry("CROSSBOW", 18),
            Map.entry("FISHING_ROD", 8),
            Map.entry("TRIPWIRE_HOOK", 3),
            Map.entry("STRING", 1),
            Map.entry("STICK", 1),
            Map.entry("BONE", 1),
            Map.entry("ROTTEN_FLESH", 1),
            Map.entry("LEATHER", 4),
            Map.entry("RABBIT_HIDE", 2),
            Map.entry("INK_SAC", 2),
            Map.entry("GLOW_INK_SAC", 6),
            Map.entry("LILY_PAD", 3),
            Map.entry("BOWL", 1),
            Map.entry("PUFFERFISH", 6),
            Map.entry("TROPICAL_FISH", 6),
            Map.entry("SALMON", 4),
            Map.entry("COD", 3),
            Map.entry("COOKED_SALMON", 7),
            Map.entry("COOKED_COD", 6),
            Map.entry("PRISMARINE_SHARD", 4),
            Map.entry("PRISMARINE_CRYSTALS", 5),
            Map.entry("SPONGE", 60),
            Map.entry("WET_SPONGE", 50),
            Map.entry("TURTLE_SCUTE", 40),
            Map.entry("ARMADILLO_SCUTE", 10),
            Map.entry("ECHO_SHARD", 90),
            Map.entry("DISC_FRAGMENT_5", 40),
            Map.entry("AMETHYST_SHARD", 6),
            Map.entry("ENDER_PEARL", 16),
            Map.entry("ENDER_EYE", 30),
            Map.entry("BLAZE_ROD", 16),
            Map.entry("GHAST_TEAR", 40),
            Map.entry("PHANTOM_MEMBRANE", 16),
            Map.entry("SLIME_BALL", 6),
            Map.entry("HONEY_BOTTLE", 8),
            Map.entry("HONEYCOMB", 6),
            Map.entry("GUNPOWDER", 4),
            Map.entry("REDSTONE", 2),
            Map.entry("LAPIS_LAZULI", 3),
            Map.entry("QUARTZ", 3),
            Map.entry("COAL", 2),
            Map.entry("CHARCOAL", 2),
            Map.entry("FLINT", 1),
            Map.entry("CLAY_BALL", 1),
            Map.entry("PAPER", 1),
            Map.entry("SUGAR", 1),
            Map.entry("WHEAT", 1),
            Map.entry("EGG", 1),
            Map.entry("FEATHER", 1),
            Map.entry("COPPER_INGOT", 1),
            Map.entry("IRON_INGOT", 4),
            Map.entry("GOLD_INGOT", 8),
            Map.entry("EMERALD", 12),
            Map.entry("DIAMOND", 60),
            Map.entry("NETHERITE_INGOT", 480),
            Map.entry("NETHERITE_SCRAP", 110),
            Map.entry("ANCIENT_DEBRIS", 110),
            Map.entry("IRON_NUGGET", 1),
            Map.entry("GOLD_NUGGET", 1),
            Map.entry("RAW_COPPER", 1),
            Map.entry("RAW_IRON", 3),
            Map.entry("RAW_GOLD", 6),
            Map.entry("COPPER_BLOCK", 9),
            Map.entry("IRON_BLOCK", 36),
            Map.entry("GOLD_BLOCK", 72),
            Map.entry("EMERALD_BLOCK", 108),
            Map.entry("DIAMOND_BLOCK", 540),
            Map.entry("NETHERITE_BLOCK", 4320),
            Map.entry("DIAMOND_ORE", 60),
            Map.entry("DEEPSLATE_DIAMOND_ORE", 60),
            Map.entry("EMERALD_ORE", 12),
            Map.entry("DEEPSLATE_EMERALD_ORE", 12));

    /** How many ingots/gems go into each kind of gear, used with the material's value. */
    private static final Map<String, Integer> GEAR = Map.ofEntries(
            Map.entry("HELMET", 5), Map.entry("CHESTPLATE", 8), Map.entry("LEGGINGS", 7), Map.entry("BOOTS", 4),
            Map.entry("SWORD", 2), Map.entry("PICKAXE", 3), Map.entry("AXE", 3), Map.entry("SHOVEL", 1),
            Map.entry("HOE", 2), Map.entry("SPEAR", 2), Map.entry("HORSE_ARMOR", 7), Map.entry("NAUTILUS_ARMOR", 7));

    /**
     * Rough value of one item in points.
     *
     * @param material       Bukkit material name, e.g. "COOKED_SALMON"
     * @param edible         whether it can be eaten
     * @param block          whether it's a placeable block
     * @param enchantLevels  sum of all enchantment levels on it (stored ones for books)
     */
    public static long basePoints(String material, boolean edible, boolean block, int enchantLevels) {
        String m = material == null ? "" : material;
        long base = rawPoints(m, edible, block);
        if (enchantLevels > 0) base += 15L * enchantLevels;
        return Math.max(1, base);
    }

    private static long rawPoints(String m, boolean edible, boolean block) {
        Integer known = KNOWN.get(m);
        if (known != null) return known;

        if (m.startsWith("MUSIC_DISC_")) return 90;
        if (m.endsWith("_SMITHING_TEMPLATE")) return m.startsWith("NETHERITE_UPGRADE") ? 300 : 120;
        if (m.endsWith("_POTTERY_SHERD")) return 30;
        if (m.endsWith("_BANNER_PATTERN")) return 20;
        if (m.endsWith("_SPAWN_EGG")) return 200;
        if (m.endsWith("_HEAD") || m.endsWith("_SKULL")) return 120;
        if (m.contains("POTION")) return m.equals("POTION") ? 12 : 18;
        if (m.equals("TIPPED_ARROW")) return 4;
        if (m.endsWith("ARROW")) return 1;

        for (Map.Entry<String, Integer> gear : GEAR.entrySet()) {
            if (!m.endsWith("_" + gear.getKey())) continue;
            String tier = m.substring(0, m.length() - gear.getKey().length() - 1);
            long unit = switch (tier) {
                case "NETHERITE" -> 60 * 4 + 480; // a diamond piece + an ingot
                case "DIAMOND" -> 60;
                case "GOLDEN" -> 8;
                case "IRON" -> 4;
                case "COPPER" -> 1;
                case "CHAINMAIL" -> 6;
                case "LEATHER" -> 4;
                case "TURTLE" -> 40;
                case "STONE", "WOODEN" -> 1;
                default -> 3;
            };
            if (tier.equals("NETHERITE")) return unit;
            return Math.max(2, unit * gear.getValue());
        }

        if (edible) {
            if (m.startsWith("COOKED_") || m.endsWith("_STEW") || m.endsWith("_SOUP")) return 6;
            if (m.equals("BREAD") || m.equals("BAKED_POTATO")) return 4;
            return 3;
        }
        if (m.contains("DIAMOND")) return 60;
        if (m.contains("EMERALD")) return 12;
        if (m.contains("GOLD")) return 8;
        if (m.contains("AMETHYST")) return 6;
        if (m.contains("COPPER")) return 3;
        if (block) {
            if (m.contains("GLAZED") || m.contains("CONCRETE") || m.contains("WOOL") || m.contains("TERRACOTTA")) return 2;
            if (m.contains("GLASS") || m.contains("LANTERN") || m.contains("CANDLE")) return 3;
            if (m.contains("DIRT") || m.contains("COBBLE") || m.equals("STONE") || m.contains("SAND")
                    || m.contains("GRAVEL") || m.contains("NETHERRACK")) return 1;
            return 2;
        }
        return 3;
    }

    /** The automatic price tag for an item worth {@code points}. */
    public static Price defaultPrice(long points) {
        return Price.forPoints(points);
    }

    /**
     * How keen a customer is on an item. Food and cheap trinkets go fast, big-ticket
     * items wait for the right customer, and anything priced well above its value
     * sits on the shelf longer (bargains fly off it).
     */
    public static double demand(long basePoints, boolean edible, Price price) {
        double interest;
        if (edible) interest = 3.0;
        else if (basePoints <= 4) interest = 2.0;
        else if (basePoints <= 20) interest = 1.5;
        else if (basePoints <= 100) interest = 1.0;
        else if (basePoints <= 600) interest = 0.55;
        else interest = 0.3;

        double ratio = price == null ? 1.0 : (double) price.points() / Math.max(1, basePoints);
        double priceFactor = Math.pow(ratio, -1.4);
        priceFactor = Math.max(0.05, Math.min(3.0, priceFactor));
        return interest * priceFactor;
    }

    /** Chance (0..1) that one browsing customer picks up this item. */
    public static double buyChance(double demand, double baseChance) {
        return Math.max(0, Math.min(0.92, demand * baseChance));
    }
}
