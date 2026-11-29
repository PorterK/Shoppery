package net.kalob.Shoppery;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PricingTest {

    private static long value(String material) {
        boolean edible = material.startsWith("COOKED_") || material.equals("BREAD") || material.equals("APPLE");
        return Pricing.basePoints(material, edible, false, 0);
    }

    @Test
    void valuableThingsAreWorthMore() {
        assertTrue(value("NETHERITE_SWORD") > value("DIAMOND_SWORD"));
        assertTrue(value("DIAMOND_SWORD") > value("IRON_SWORD"));
        assertTrue(value("IRON_SWORD") > value("WOODEN_SWORD"));
        assertTrue(value("DIAMOND_CHESTPLATE") > value("DIAMOND_BOOTS"));
        assertTrue(value("ELYTRA") > value("SADDLE"));
        assertTrue(value("ENCHANTED_GOLDEN_APPLE") > value("GOLDEN_APPLE"));
        assertTrue(value("MUSIC_DISC_CAT") > value("STICK"));
    }

    @Test
    void enchantmentsAddValue() {
        assertTrue(Pricing.basePoints("FISHING_ROD", false, false, 3) > Pricing.basePoints("FISHING_ROD", false, false, 0));
    }

    @Test
    void everythingHasAPrice() {
        for (String m : new String[]{"DIRT", "STONE", "UNKNOWN_FUTURE_ITEM", "", "COOKED_SALMON", "DIAMOND_PICKAXE", "PICKAXE"}) {
            assertTrue(Pricing.basePoints(m, false, true, 0) >= 1, m);
            assertNotNull(Pricing.defaultPrice(Pricing.basePoints(m, false, true, 0)));
        }
    }

    @Test
    void fishAndFoodAreCheap() {
        Price salmon = Pricing.defaultPrice(value("COOKED_SALMON"));
        assertTrue(salmon.resource() == Resource.COPPER || salmon.resource() == Resource.IRON, salmon.key());
    }

    @Test
    void foodSellsFasterThanTreasure() {
        long bread = value("BREAD");
        long beacon = value("BEACON");
        assertTrue(Pricing.demand(bread, true, Pricing.defaultPrice(bread)) > Pricing.demand(beacon, false, Pricing.defaultPrice(beacon)));
    }

    @Test
    void overpricedThingsSitLonger() {
        long v = value("SADDLE");
        double fair = Pricing.demand(v, false, Pricing.defaultPrice(v));
        double steep = Pricing.demand(v, false, new Price(5, Resource.DIAMOND));
        double bargain = Pricing.demand(v, false, new Price(1, Resource.IRON));
        assertTrue(steep < fair);
        assertTrue(bargain > fair);
    }

    @Test
    void buyChanceIsAProbability() {
        assertTrue(Pricing.buyChance(100, 1) <= 1);
        assertTrue(Pricing.buyChance(0, 0.3) >= 0);
    }
}
