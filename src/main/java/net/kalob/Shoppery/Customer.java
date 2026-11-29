package net.kalob.Shoppery;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * One villager visiting a shop: comes in the door, browses a shelf or chest or two,
 * maybe picks something up, pays at the register in resources, and heads home.
 */
final class Customer {

    enum State { ARRIVING, TO_SHELF, BROWSING, TO_REGISTER, PAYING, LEAVING, GONE }

    private static final String[] NAMES = {
            "Mabel", "Otis", "Pip", "Juniper", "Clover", "Basil", "Hazel", "Fern", "Milo", "Poppy", "Rosie",
            "Barnaby", "Wren", "Tilly", "Hugo", "Marigold", "Olive", "Pebble", "Bramble", "Daisy", "Ziggy",
            "Willow", "Archie", "Biscuit", "Maple", "Sprout", "Nell", "Gus", "Pumpkin", "Teddy"};
    private static final Villager.Type[] TYPES = {
            Villager.Type.PLAINS, Villager.Type.DESERT, Villager.Type.JUNGLE, Villager.Type.SAVANNA,
            Villager.Type.SNOW, Villager.Type.SWAMP, Villager.Type.TAIGA};
    private static final Villager.Profession[] OUTFITS = {
            Villager.Profession.NONE, Villager.Profession.FARMER, Villager.Profession.FISHERMAN, Villager.Profession.SHEPHERD,
            Villager.Profession.LEATHERWORKER, Villager.Profession.LIBRARIAN, Villager.Profession.CARTOGRAPHER,
            Villager.Profession.CLERIC, Villager.Profession.BUTCHER, Villager.Profession.FLETCHER, Villager.Profession.MASON};
    private static final String[] HAPPY = {
            "Ooh, just what I needed!", "This is perfect!", "I'll take it!", "How lovely!", "My spouse will love this.",
            "What a find!", "Hrmm! Yes!"};
    private static final String[] BROWSE_ONLY = {
            "Just looking, thanks!", "Lovely shop!", "I'll come back later.", "Hrmm...", "Maybe next time."};

    private final ShopperyPlugin plugin;
    private final Shop shop;
    private final Villager villager;
    private final String name;
    private final boolean eager;
    private State state = State.ARRIVING;
    private Walker walker;
    private int wait;
    private int age;
    private int visits;
    private int bought;
    private Stock.Fixture browsing;
    private Sale carrying;

    /** Something they've picked up and still have to pay for. */
    record Sale(String material, int quantity, Resource resource, long total) {}

    /**
     * @param eager always buy something if there's stock, and browse quickly (for {@code /shop invite} tests)
     */
    Customer(ShopperyPlugin plugin, Shop shop, Location door, boolean eager) {
        this.plugin = plugin;
        this.shop = shop;
        this.eager = eager;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        this.name = NAMES[random.nextInt(NAMES.length)];
        World world = door.getWorld();
        this.villager = world.spawn(door, Villager.class, v -> {
            // Unaware rather than AI-off: no villager brain, but gravity still works, which pathfinding needs.
            v.setAware(false);
            v.setInvulnerable(true);
            v.setSilent(true);
            v.setPersistent(false);
            v.setRemoveWhenFarAway(false);
            v.setCollidable(false);
            v.setCanPickupItems(false);
            v.setVillagerType(TYPES[random.nextInt(TYPES.length)]);
            Villager.Profession outfit = OUTFITS[random.nextInt(OUTFITS.length)];
            v.setProfession(outfit);
            if (outfit != Villager.Profession.NONE) v.setVillagerLevel(1 + random.nextInt(5));
            if (random.nextInt(8) == 0) v.setBaby();
            v.customName(Text.mm("<#f7d6a0>" + name));
            v.setCustomNameVisible(true);
            v.setRotation(door.getYaw(), 0f);
            v.getPersistentDataContainer().set(plugin.customerKey(), PersistentDataType.STRING, shop.id());
        });
        world.spawnParticle(Particle.CLOUD, door.clone().add(0, 1, 0), 8, 0.25, 0.4, 0.25, 0.01);
        ShopperyPlugin.sound(world, door, "block.note_block.bell", 0.9f, 1.6f);
        wait = 20;
        shop.countCustomer();
    }

    Villager villager() { return villager; }

    Shop shop() { return shop; }

    State state() { return state; }

    String name() { return name; }

    boolean gone() { return state == State.GONE; }

    int bought() { return bought; }

    /** Runs every tick. */
    void tick() {
        if (state == State.GONE) return;
        age++;
        if (!villager.isValid()) {
            finishNow();
            return;
        }
        if (age > 20 * 60 * 3 && state != State.LEAVING) {
            payNowIfCarrying();
            vanish();
            return;
        }
        if (wait > 0) {
            wait--;
            if (state == State.BROWSING && wait % 25 == 12) glance();
            return;
        }
        if (walker != null) {
            if (!walker.tick()) return;
            walker = null;
            arrived();
            return;
        }
        decide();
    }

    // ---- the visit ---------------------------------------------------------------------------

    private void decide() {
        switch (state) {
            case ARRIVING, BROWSING -> {
                if (state == State.BROWSING) {
                    if (tryBuy()) return;
                    visits++;
                }
                if (!shop.open() || visits >= 2 + (eager ? 2 : 0) || !goBrowse()) leave(visits > 0 && bought == 0);
            }
            case PAYING -> {
                pay();
                if (shop.open() && bought < plugin.settings().maxItems()
                        && ThreadLocalRandom.current().nextDouble() < 0.3 && goBrowse()) return;
                leave(false);
            }
            default -> {
            }
        }
    }

    /** Heads to a random shelf, chest or barrel that has something in it. */
    private boolean goBrowse() {
        List<Stock.Fixture> stocked = Stock.stocked(shop, villager.getWorld());
        if (browsing != null && stocked.size() > 1) stocked.removeIf(f -> f.block().equals(browsing.block()));
        if (stocked.isEmpty()) return false;
        // Shelves are on display, so they catch the eye more.
        List<Stock.Fixture> weighted = new ArrayList<>();
        for (Stock.Fixture f : stocked) {
            weighted.add(f);
            if (f.shelf()) weighted.add(f);
        }
        Stock.Fixture pick = weighted.get(ThreadLocalRandom.current().nextInt(weighted.size()));
        Location spot = Stock.spotBeside(pick.block(), villager.getLocation(), shop.box());
        if (spot == null) spot = pick.block().getLocation().add(0.5, 1, 0.5);
        browsing = pick;
        state = State.TO_SHELF;
        walker = new Walker(plugin, villager, spot, plugin.settings().walkSpeed());
        return true;
    }

    private void arrived() {
        switch (state) {
            case TO_SHELF -> {
                state = State.BROWSING;
                look(browsing.block());
                ThreadLocalRandom random = ThreadLocalRandom.current();
                var s = plugin.settings();
                wait = eager ? 30 : 20 * (s.browseMin() + random.nextInt(s.browseMax() - s.browseMin() + 1));
            }
            case TO_REGISTER -> {
                state = State.PAYING;
                Block register = ShopperyPlugin.block(shop.register());
                if (register != null) look(register);
                wait = 30;
            }
            case LEAVING -> vanish();
            default -> {
            }
        }
    }

    /** Looks over what's on the shelf and maybe picks something. */
    private boolean tryBuy() {
        Stock.Fixture fixture = browsing;
        if (fixture == null || !shop.open()) return false;
        Block block = fixture.block();
        if (!ShopperyPlugin.isFixture(block)) return false;
        Inventory inventory = fixture.inventory();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double base = plugin.settings().buyChance();

        List<Integer> wanted = new ArrayList<>();
        List<Double> weights = new ArrayList<>();
        ItemStack[] contents = inventory.getContents();
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (item == null || item.getType().isAir()) continue;
            double demand = plugin.demand(shop, item);
            if (eager || random.nextDouble() < Pricing.buyChance(demand, base)) {
                wanted.add(slot);
                weights.add(demand);
            }
        }
        if (wanted.isEmpty()) return false;

        double total = 0;
        for (double w : weights) total += w;
        double roll = random.nextDouble() * total;
        int slot = wanted.getLast();
        for (int i = 0; i < wanted.size(); i++) {
            roll -= weights.get(i);
            if (roll <= 0) {
                slot = wanted.get(i);
                break;
            }
        }
        ItemStack item = inventory.getItem(slot);
        if (item == null || item.getType().isAir()) return false;

        // Cheap things sometimes go in twos or threes.
        int quantity = 1;
        if (item.getAmount() > 1 && plugin.value(item) <= 8 && random.nextInt(3) == 0) {
            quantity = Math.min(item.getAmount(), 2 + random.nextInt(2));
        }
        Price price = plugin.priceOf(shop, item);
        ItemStack held = item.clone();
        held.setAmount(1);
        String material = item.getType().name();
        if (item.getAmount() <= quantity) {
            inventory.setItem(slot, null);
        } else {
            ItemStack rest = item.clone();
            rest.setAmount(item.getAmount() - quantity);
            inventory.setItem(slot, rest);
        }

        carrying = new Sale(material, quantity, price.resource(), (long) price.amount() * quantity);
        bought++;
        villager.getEquipment().setItemInMainHand(held);
        Location head = villager.getLocation().add(0, 2.1, 0);
        villager.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, head, 6, 0.3, 0.2, 0.3, 0);
        ShopperyPlugin.sound(villager.getWorld(), head, "entity.villager.yes", 0.8f, 1.1f);
        say(HAPPY[random.nextInt(HAPPY.length)]);
        goToRegister();
        return true;
    }

    private void goToRegister() {
        Block register = ShopperyPlugin.block(shop.register());
        Location spot = register == null ? null : Stock.spotBeside(register, villager.getLocation(), shop.box());
        state = State.TO_REGISTER;
        if (spot == null) {
            // No register to walk to: pay where they stand (it'll go on the shop's tab).
            walker = null;
            arrived();
            return;
        }
        walker = new Walker(plugin, villager, spot, plugin.settings().walkSpeed());
    }

    /** Hands over the resources at the register. */
    private void pay() {
        if (carrying == null) return;
        Sale sale = carrying;
        carrying = null;
        long owed = plugin.deposit(shop, sale.resource(), sale.total());
        shop.recordSale(sale.material(), sale.quantity(), sale.resource(), sale.total(), owed);
        villager.getEquipment().setItemInMainHand(null);

        World world = villager.getWorld();
        Block register = ShopperyPlugin.block(shop.register());
        Location at = register != null ? register.getLocation().add(0.5, 1.1, 0.5) : villager.getLocation().add(0, 1.5, 0);
        world.spawnParticle(Particle.HAPPY_VILLAGER, at, 10, 0.3, 0.2, 0.3, 0);
        ShopperyPlugin.sound(world, at, "block.note_block.bell", 1f, 2f);
        ShopperyPlugin.sound(world, at, "entity.experience_orb.pickup", 0.7f, 1.4f);

        if (plugin.settings().announceSales()) {
            String what = (sale.quantity() > 1 ? sale.quantity() + "× " : "") + Text.itemName(sale.material());
            String paid = sale.resource().color() + sale.total() + " " + sale.resource().label() + "</color>";
            String msg = "<#f7d6a0>" + name + "</#f7d6a0> <gray>bought</gray> <white>" + what + "</white> <gray>for</gray> "
                    + paid + " <gray>at</gray> <#f4a7b9>" + Text.esc(shop.name()) + "</#f4a7b9><gray>!</gray>";
            if (owed > 0) msg += " <yellow>(The register's full: " + owed + " waiting in <white>/shop collect</white>.)";
            plugin.tellOwner(shop, msg);
        }
    }

    private void leave(boolean browsedOnly) {
        if (browsedOnly) {
            say(BROWSE_ONLY[ThreadLocalRandom.current().nextInt(BROWSE_ONLY.length)]);
            villager.getWorld().spawnParticle(Particle.SMOKE, villager.getLocation().add(0, 2.1, 0), 3, 0.15, 0.1, 0.15, 0);
        }
        state = State.LEAVING;
        Location door = ShopperyPlugin.location(shop.door());
        if (door == null || door.getWorld() != villager.getWorld()) {
            vanish();
            return;
        }
        door.setYaw(door.getYaw() + 180);
        walker = new Walker(plugin, villager, door, plugin.settings().walkSpeed());
    }

    /** Shop closed: anyone not holding something heads out; anyone holding something still pays first. */
    void shopClosed() {
        if (state == State.GONE || state == State.LEAVING) return;
        if (carrying != null) return;
        walker = null;
        wait = 0;
        leave(false);
    }

    // ---- endings -----------------------------------------------------------------------------

    private void payNowIfCarrying() {
        if (carrying != null) pay();
    }

    /** Out the door in a puff. */
    private void vanish() {
        if (state == State.GONE) return;
        state = State.GONE;
        if (villager.isValid()) {
            Location at = villager.getLocation();
            at.getWorld().spawnParticle(Particle.CLOUD, at.clone().add(0, 1, 0), 8, 0.25, 0.4, 0.25, 0.01);
            villager.remove();
        }
    }

    /** The server's stopping or their chunk unloaded: settle up and go. */
    void finishNow() {
        if (state == State.GONE) return;
        payNowIfCarrying();
        state = State.GONE;
        if (villager.isValid()) villager.remove();
    }

    // ---- little touches ----------------------------------------------------------------------

    private void look(Block block) {
        Location at = villager.getLocation();
        double dx = block.getX() + 0.5 - at.getX();
        double dy = block.getY() + 0.5 - (at.getY() + 1.6);
        double dz = block.getZ() + 0.5 - at.getZ();
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        villager.setRotation(yaw, Math.max(-50, Math.min(50, pitch)));
    }

    /** Glances along the shelf while thinking. */
    private void glance() {
        if (browsing == null) return;
        Location at = villager.getLocation();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        villager.setRotation(at.getYaw() + (random.nextFloat() - 0.5f) * 50f, at.getPitch());
        if (random.nextInt(3) == 0) ShopperyPlugin.sound(villager.getWorld(), at, "entity.villager.ambient", 0.5f, 1f);
    }

    /** A line of chat for players nearby. */
    private void say(String line) {
        Location at = villager.getLocation();
        for (Player player : villager.getWorld().getPlayers()) {
            if (player.getLocation().distanceSquared(at) <= 12 * 12) {
                player.sendMessage(Text.mm("<#f7d6a0>" + name + "</#f7d6a0> <dark_gray>»</dark_gray> <white>" + line));
            }
        }
    }

    /** What they're holding (for tests). */
    Sale carrying() { return carrying; }
}
