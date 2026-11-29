package net.kalob.Shoppery;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PriceTest {

    @Test
    void parsesFriendlyText() {
        assertEquals(new Price(3, Resource.IRON), Price.parse("3 iron"));
        assertEquals(new Price(3, Resource.IRON), Price.parse("3iron"));
        assertEquals(new Price(3, Resource.IRON), Price.parse("iron 3"));
        assertEquals(new Price(1, Resource.DIAMOND), Price.parse("1 Diamond"));
        assertEquals(new Price(2, Resource.EMERALD), Price.parse("2 emeralds"));
        assertEquals(new Price(5, Resource.NETHERITE), Price.parse("5 netherite_ingot"));
        assertEquals(new Price(4, Resource.COPPER), Price.parse("4x copper"));
        assertEquals(new Price(7, Resource.GOLD), Price.parse("7 gold ingots"));
    }

    @Test
    void rejectsNonsense() {
        assertNull(Price.parse("iron"));
        assertNull(Price.parse("3"));
        assertNull(Price.parse("0 iron"));
        assertNull(Price.parse("3 dirt"));
        assertNull(Price.parse("1 2 iron"));
        assertNull(Price.parse(""));
        assertNull(Price.parse(null));
        assertNull(Price.parse("99999999999 iron"));
    }

    @Test
    void roundTripsThroughItsKey() {
        for (Resource r : Resource.values()) {
            Price p = new Price(12, r);
            assertEquals(p, Price.parse(p.key()));
        }
    }

    @Test
    void forPointsPicksAFriendlyResource() {
        assertEquals(Resource.COPPER, Price.forPoints(2).resource());
        assertEquals(Resource.IRON, Price.forPoints(8).resource());
        assertEquals(Resource.EMERALD, Price.forPoints(30).resource());
        assertEquals(Resource.DIAMOND, Price.forPoints(120).resource());
        assertEquals(Resource.NETHERITE, Price.forPoints(1000).resource());
        assertTrue(Price.forPoints(0).amount() >= 1);
        assertTrue(Price.forPoints(Long.MAX_VALUE / 2).amount() <= Price.MAX_AMOUNT);
    }

    @Test
    void forPointsStaysCloseToTheValue() {
        for (long points = 1; points < 5000; points += 7) {
            Price p = Price.forPoints(points);
            double ratio = (double) p.points() / points;
            assertTrue(ratio > 0.6 && ratio < 1.6, points + " -> " + p.key());
        }
    }
}
