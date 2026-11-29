package net.kalob.Shoppery;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * In-server integration test, run by CI against a real Paper server:
 * {@code java -Dshoppery.selftest=true -jar paper.jar}.
 * Builds a little shop, stocks a chest and a shelf, sends in a customer and
 * waits for them to buy something and pay at the register, then writes
 * {@code plugins/Shoppery/selftest-result.txt} and shuts the server down.
 */
final class SelfTest {

    static final String PROPERTY = "shoppery.selftest";

    private final ShopperyPlugin plugin;
    private final List<String> failures = new ArrayList<>();
    private final List<String> notes = new ArrayList<>();
    private World world;
    private int ox, oy, oz;
    private Shop shop;
    private Block chest, shelf, register, sign;
    private Customer customer;
    private int startItems;

    SelfTest(ShopperyPlugin plugin) {
        this.plugin = plugin;
    }

    void start() {
        Bukkit.getScheduler().runTaskLater(plugin, this::setUp, 60L);
    }

    private void setUp() {
        plugin.getLogger().info("Starting self-test");
        step("pricing", this::checkPricing);
        step("build a test shop", this::buildShop);
        step("open/closed sign", this::checkSign);
        step("full register puts payment on the tab", this::checkOverflow);
        step("data.yml round trip", this::checkPersistence);
        step("reload", () -> { for (int i = 0; i < 3; i++) plugin.reload(); });
        if (shop == null) {
            finish();
            return;
        }
        step("customer arrives", () -> {
            customer = plugin.customers().send(shop, true);
            expect(customer != null, "send() returned null");
            expect(customer != null && customer.villager().isValid(), "customer villager didn't spawn");
        });
        if (customer == null) {
            finish();
            return;
        }
        int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            ticks[0] += 10;
            boolean paid = shop.sold() >= 1 && registerHolds() > 0;
            if (paid || ticks[0] >= 900) {
                task.cancel();
                step("customer bought something and paid", () -> checkSale(paid, ticks[0]));
                step("closing sends customers home", this::checkClose);
                Bukkit.getScheduler().runTaskLater(plugin, this::finish, 200L);
            }
        }, 10L, 10L);
    }

    private void checkPricing() {
        Price salmon = plugin.priceOf(dummyShop(), new ItemStack(Material.COOKED_SALMON));
        expect(salmon.resource() == Resource.COPPER || salmon.resource() == Resource.IRON,
                "cooked salmon should cost copper or iron, got " + salmon.key());
        Price sword = plugin.priceOf(dummyShop(), new ItemStack(Material.DIAMOND_SWORD));
        expect(sword.resource() == Resource.EMERALD || sword.resource() == Resource.DIAMOND,
                "diamond sword priced oddly: " + sword.key());
        expect(plugin.demand(dummyShop(), new ItemStack(Material.BREAD)) > plugin.demand(dummyShop(), new ItemStack(Material.DIAMOND_BLOCK)),
                "bread should sell faster than diamond blocks");
        notes.add("salmon " + salmon.key() + ", diamond sword " + sword.key());
    }

    private Shop dummyShop() {
        return new Shop("Dummy", new UUID(0, 1), "Test", "world", 0, 0, 0, 2, 1, 1);
    }

    private void buildShop() {
        world = Bukkit.getWorlds().getFirst();
        Location spawn = world.getSpawnLocation();
        ox = spawn.getBlockX() + 40;
        oz = spawn.getBlockZ() + 40;
        oy = world.getHighestBlockYAt(ox, oz) + 1;
        for (int cx = (ox - 16) >> 4; cx <= (ox + 16) >> 4; cx++) {
            for (int cz = (oz - 16) >> 4; cz <= (oz + 16) >> 4; cz++) world.setChunkForceLoaded(cx, cz, true);
        }
        // A plank floor, cleared air above it.
        for (int x = ox - 9; x <= ox + 9; x++) {
            for (int z = oz - 9; z <= oz + 9; z++) {
                world.getBlockAt(x, oy - 1, z).setType(Material.OAK_PLANKS, false);
                for (int y = oy; y <= oy + 4; y++) world.getBlockAt(x, y, z).setType(Material.AIR, false);
            }
        }
        chest = world.getBlockAt(ox + 3, oy, oz + 2);
        chest.setType(Material.CHEST);
        register = world.getBlockAt(ox - 3, oy, oz + 2);
        register.setType(Material.BARREL);
        shelf = world.getBlockAt(ox, oy + 1, oz + 5);
        shelf.setType(Material.OAK_SHELF);
        world.getBlockAt(ox, oy + 1, oz + 6).setType(Material.OAK_PLANKS);

        Inventory chestInv = Stock.inventoryOf(chest.getState(false));
        expect(chestInv != null, "chest isn't a fixture");
        if (chestInv != null) {
            chestInv.addItem(new ItemStack(Material.COOKED_SALMON, 5));
            chestInv.addItem(new ItemStack(Material.BREAD, 3));
        }
        Inventory shelfInv = Stock.inventoryOf(shelf.getState(false));
        expect(shelfInv != null, "shelf isn't a fixture");
        if (shelfInv != null) shelfInv.setItem(0, new ItemStack(Material.COOKIE, 4));

        shop = new Shop("Self Test Shop", new UUID(0, 42), "SelfTest", world.getName(), ox, oy, oz, 8, 2, 6);
        shop.setDoor(new Shop.Spot(world.getName(), ox + 0.5, oy, oz - 6 + 0.5, 0f));
        shop.setRegister(ShopperyPlugin.pos(register));
        plugin.data().add(shop);
        plugin.setOpen(shop, true);

        expect(Stock.fixtures(shop, world).size() == 2, "expected 2 fixtures (chest + shelf), found " + Stock.fixtures(shop, world).size());
        expect(plugin.shopAt(chest) == shop, "shopAt(chest) should find the shop");
        expect(Stock.spotBeside(chest, null, shop.box()) != null, "no standing spot next to the chest");
        expect(Stock.spotBeside(shelf, null, shop.box()) != null, "no standing spot in front of the shelf");
        String problem = plugin.customers().whyNot(shop);
        expect(problem == null || problem.startsWith("Customers only come"), "shop not ready: " + problem);
        startItems = stockCount();
    }

    private void checkSign() {
        if (shop == null) return;
        sign = world.getBlockAt(ox + 1, oy, oz - 4);
        sign.setType(Material.OAK_SIGN);
        shop.addSign(ShopperyPlugin.pos(sign));
        plugin.setOpen(shop, false);
        expect(signLine().contains("CLOSED"), "sign should say CLOSED, says '" + signLine() + "'");
        plugin.setOpen(shop, true);
        expect(signLine().contains("OPEN"), "sign should say OPEN, says '" + signLine() + "'");
        expect(sign.getState(false) instanceof Sign s && s.isWaxed(), "sign should be waxed");
    }

    private String signLine() {
        if (!(sign.getState(false) instanceof Sign s)) return "(not a sign)";
        return Text.plain(s.getSide(Side.FRONT).line(2));
    }

    private void checkOverflow() {
        if (shop == null) return;
        Block full = world.getBlockAt(ox + 6, oy, oz - 6);
        full.setType(Material.BARREL);
        Inventory inv = Stock.inventoryOf(full.getState(false));
        if (inv == null) {
            failures.add("test barrel has no inventory");
            return;
        }
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, new ItemStack(Material.STONE, 64));
        Shop tmp = new Shop("Overflow", new UUID(0, 7), "T", world.getName(), ox, oy, oz, 8, 2, 6);
        tmp.setRegister(ShopperyPlugin.pos(full));
        long owed = plugin.deposit(tmp, Resource.IRON, 5);
        expect(owed == 5, "full register should owe 5, owed " + owed);
        full.setType(Material.AIR);
    }

    private void checkPersistence() {
        if (shop == null) return;
        shop.setPrice("COOKIE", new Price(2, Resource.COPPER));
        ShopData copy = new ShopData();
        try {
            List<String> warnings = copy.loadFromString(plugin.data().saveToString());
            expect(warnings.isEmpty(), "load warnings: " + warnings);
        } catch (Exception e) {
            failures.add("reload of data failed: " + e);
            return;
        }
        Shop back = copy.get("Self Test Shop");
        expect(back != null, "shop missing after round trip");
        if (back == null) return;
        expect(back.register() != null && back.register().equals(shop.register()), "register lost");
        expect(back.door() != null, "door lost");
        expect(back.open() == shop.open(), "open flag lost");
        expect(new Price(2, Resource.COPPER).equals(back.price("COOKIE")), "cookie price lost");
        expect(back.signs().equals(shop.signs()), "signs lost");
    }

    private void checkSale(boolean paid, int ticks) {
        expect(paid, "no sale after " + ticks + " ticks (state " + (customer == null ? "?" : customer.state()) + ")");
        expect(stockCount() < startItems, "nothing left the shelves (" + stockCount() + " of " + startItems + ")");
        long earned = 0;
        for (Resource r : Resource.values()) earned += shop.earned(r);
        expect(earned > 0, "shop earned nothing");
        expect(Walker.walkedLegs > 0, "customers never walked a real path (every leg poofed)");
        notes.add("sale after " + ticks + " ticks; register holds " + registerHolds() + " resource items; "
                + "legs walked " + Walker.walkedLegs + ", poofed " + Walker.poofedLegs + " (last problem: " + Walker.lastRouteProblem + ")");
    }

    private void checkClose() {
        plugin.setOpen(shop, false);
        Customer c = plugin.customers().send(shop, false);
        // Even a customer sent to a closed shop just leaves.
        expect(c != null, "send() failed");
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (c != null && !c.gone() && c.state() != Customer.State.LEAVING) {
                failures.add("customer stayed after closing (state " + c.state() + ")");
            }
        }, 60L);
    }

    private int stockCount() {
        int n = 0;
        for (Stock.Fixture f : Stock.fixtures(shop, world)) {
            for (ItemStack item : f.inventory().getContents()) if (item != null && !item.getType().isAir()) n += item.getAmount();
        }
        return n;
    }

    private int registerHolds() {
        Inventory inv = Stock.inventoryOf(register.getState(false));
        if (inv == null) return 0;
        int n = 0;
        for (ItemStack item : inv.getContents()) {
            if (item == null) continue;
            for (Resource r : Resource.values()) if (item.getType().name().equals(r.material())) n += item.getAmount();
        }
        return n;
    }

    private void step(String name, Runnable check) {
        try {
            check.run();
            notes.add("ok: " + name);
        } catch (Exception | LinkageError e) {
            failures.add(name + " threw " + e);
            plugin.getLogger().severe(name + " threw " + e);
            for (StackTraceElement el : e.getStackTrace()) {
                if (el.getClassName().startsWith("net.kalob")) plugin.getLogger().severe("  at " + el);
            }
        }
    }

    private void expect(boolean condition, String message) {
        if (!condition) failures.add(message);
    }

    private void finish() {
        if (shop != null) {
            plugin.customers().removed(shop);
            plugin.data().remove(shop);
        }
        List<String> lines = new ArrayList<>();
        lines.add(failures.isEmpty() ? "PASS" : "FAIL");
        failures.forEach(f -> lines.add("FAIL: " + f));
        lines.addAll(notes);
        try {
            Path out = plugin.getDataFolder().toPath().resolve("selftest-result.txt");
            Files.createDirectories(out.getParent());
            Files.write(out, lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not write self-test result: " + e);
        }
        lines.forEach(plugin.getLogger()::info);
        Bukkit.shutdown();
    }
}
