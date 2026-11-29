package net.kalob.Shoppery;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ShopTest {

    private static Shop shop(String name, int x, int z) {
        return new Shop(name, UUID.randomUUID(), "Kendra", "world", x, 64, z, 8, 2, 6);
    }

    @Test
    void boxCoversTheArea() {
        Shop s = shop("Cozy Corner", 100, 200);
        assertTrue(s.box().contains("world", 100, 64, 200));
        assertTrue(s.box().contains("world", 108, 70, 192));
        assertFalse(s.box().contains("world", 109, 64, 200));
        assertFalse(s.box().contains("world", 100, 71, 200));
        assertFalse(s.box().contains("world_nether", 100, 64, 200));
        assertEquals(17, s.box().sizeX());
    }

    @Test
    void neighboursCantOverlap() {
        assertTrue(shop("A", 0, 0).box().overlaps(shop("B", 16, 0).box()));
        assertFalse(shop("A", 0, 0).box().overlaps(shop("B", 17, 0).box()));
    }

    @Test
    void idsIgnoreCaseAndPunctuation() {
        assertEquals("kendrascozycorner", Shop.idFor("Kendra's Cozy Corner"));
        assertEquals(Shop.idFor("kendras cozy corner"), Shop.idFor("Kendra's Cozy Corner"));
    }

    @Test
    void ownerAndHelpersCanManage() {
        Shop s = shop("A", 0, 0);
        UUID friend = UUID.randomUUID();
        assertTrue(s.canManage(s.owner()));
        assertFalse(s.canManage(friend));
        assertTrue(s.trust(friend));
        assertTrue(s.canManage(friend));
        assertFalse(s.trust(s.owner()));
        assertTrue(s.untrust(friend));
        assertFalse(s.canManage(friend));
    }

    @Test
    void salesAreCounted() {
        Shop s = shop("A", 0, 0);
        s.recordSale("COOKED_SALMON", 2, Resource.IRON, 4, 0);
        s.recordSale("COOKED_SALMON", 1, Resource.IRON, 2, 1);
        s.recordSale("DIAMOND_SWORD", 1, Resource.DIAMOND, 3, 0);
        assertEquals(4, s.sold());
        assertEquals(6, s.earned(Resource.IRON));
        assertEquals(1, s.owed(Resource.IRON));
        assertEquals("COOKED_SALMON", s.bestSellers(1).getFirst().getKey());
        s.reduceOwed(Resource.IRON, 5);
        assertFalse(s.owesAnything());
    }

    @Test
    void savesAndLoads() throws Exception {
        ShopData data = new ShopData();
        Shop s = shop("Kendra's Cozy Corner", 10, 20);
        s.setOpen(true);
        s.setRegister(new Shop.Pos("world", 12, 64, 21));
        s.setDoor(new Shop.Spot("world", 10.5, 64, 14.5, 180f));
        s.addSign(new Shop.Pos("world", 9, 65, 14));
        s.setPrice("COOKED_SALMON", new Price(2, Resource.IRON));
        UUID friend = UUID.randomUUID();
        s.trust(friend);
        s.recordSale("COOKED_SALMON", 3, Resource.IRON, 6, 2);
        s.countCustomer();
        data.add(s);

        ShopData back = new ShopData();
        assertTrue(back.loadFromString(data.saveToString()).isEmpty());
        Shop b = back.get("kendras cozy corner");
        assertNotNull(b);
        assertEquals("Kendra's Cozy Corner", b.name());
        assertEquals(s.owner(), b.owner());
        assertTrue(b.open());
        assertEquals(s.register(), b.register());
        assertEquals(s.door(), b.door());
        assertEquals(s.signs(), b.signs());
        assertEquals(new Price(2, Resource.IRON), b.price("COOKED_SALMON"));
        assertTrue(b.canManage(friend));
        assertEquals(3, b.sold());
        assertEquals(1, b.customers());
        assertEquals(6, b.earned(Resource.IRON));
        assertEquals(2, b.owed(Resource.IRON));
        assertEquals(s.box(), b.box());
        assertFalse(back.dirty());
    }

    @Test
    void renameKeepsEverything() {
        ShopData data = new ShopData();
        Shop s = shop("Old Name", 0, 0);
        s.setOpen(true);
        data.add(s);
        data.rename(s, "New Name");
        assertNull(data.get("Old Name"));
        assertSame(s, data.get("new name"));
        assertTrue(s.open());
    }

    @Test
    void badEntriesAreSkipped() throws Exception {
        ShopData data = new ShopData();
        var warnings = data.loadFromString("shops:\n  broken:\n    name: Broken\n    owner: not-a-uuid\n");
        assertEquals(1, warnings.size());
        assertTrue(data.all().isEmpty());
    }

    @Test
    void itemNamesReadNicely() {
        assertEquals("Cooked Salmon", Text.itemName("COOKED_SALMON"));
        assertEquals("Diamond", Text.itemName("DIAMOND"));
    }
}
