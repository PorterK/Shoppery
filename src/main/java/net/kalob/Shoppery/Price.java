package net.kalob.Shoppery;

import java.util.Locale;

/** A price tag: a whole number of one resource, e.g. 3 iron. */
public record Price(int amount, Resource resource) {

    public static final int MAX_AMOUNT = 64 * 27;

    public Price {
        if (resource == null) throw new IllegalArgumentException("resource");
        if (amount < 1) throw new IllegalArgumentException("amount must be at least 1: " + amount);
        if (amount > MAX_AMOUNT) throw new IllegalArgumentException("amount too big: " + amount);
    }

    public long points() {
        return (long) amount * resource.points();
    }

    /** "3 iron" */
    public String key() {
        return amount + " " + resource.key();
    }

    /** "3 Iron" with colour, for chat. */
    public String pretty() {
        return resource.color() + amount + " " + resource.label() + "</color>";
    }

    /** Parses "3 iron", "3iron", "iron 3", "1 diamond". Returns null if it doesn't make sense. */
    public static Price parse(String text) {
        if (text == null) return null;
        String t = text.trim().toLowerCase(Locale.ROOT).replace("x", " ");
        String digits = t.replaceAll("[^0-9]", " ").trim();
        String words = t.replaceAll("[0-9]", " ").trim();
        if (digits.isEmpty() || words.isEmpty() || digits.contains(" ")) return null;
        Resource resource = Resource.parse(words);
        if (resource == null) return null;
        try {
            int amount = Integer.parseInt(digits);
            if (amount < 1 || amount > MAX_AMOUNT) return null;
            return new Price(amount, resource);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * The friendliest price for something worth {@code points}: a handful of copper
     * for cheap things, iron for everyday things, emeralds, then diamonds, then netherite.
     */
    public static Price forPoints(long points) {
        long p = Math.max(1, points);
        Resource resource;
        if (p < Resource.IRON.points() * 1) resource = Resource.COPPER;
        else if (p < Resource.EMERALD.points() * 2) resource = Resource.IRON;
        else if (p < Resource.DIAMOND.points()) resource = Resource.EMERALD;
        else if (p < Resource.NETHERITE.points()) resource = Resource.DIAMOND;
        else resource = Resource.NETHERITE;
        long amount = Math.max(1, Math.round((double) p / resource.points()));
        return new Price((int) Math.min(MAX_AMOUNT, amount), resource);
    }
}
