package net.kalob.Shoppery;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** Sends customers to open shops now and then, and keeps every visit moving. */
final class Customers {

    private final ShopperyPlugin plugin;
    private final List<Customer> active = new ArrayList<>();
    private final Map<String, Long> nextArrival = new HashMap<>();
    private BukkitTask task;
    private long clock;

    Customers(ShopperyPlugin plugin) {
        this.plugin = plugin;
    }

    void start() {
        if (task == null) task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    List<Customer> active() {
        active.removeIf(Customer::gone);
        return List.copyOf(active);
    }

    int count(Shop shop) {
        int n = 0;
        for (Customer c : active) if (!c.gone() && c.shop() == shop) n++;
        return n;
    }

    boolean isCustomer(Entity entity) {
        return entity.getPersistentDataContainer().has(plugin.customerKey(), PersistentDataType.STRING);
    }

    boolean isActive(Entity entity) {
        for (Customer c : active) if (!c.gone() && c.villager().equals(entity)) return true;
        return false;
    }

    Customer customer(Entity entity) {
        for (Customer c : active) if (!c.gone() && c.villager().equals(entity)) return c;
        return null;
    }

    private void tick() {
        clock++;
        for (Iterator<Customer> it = active.iterator(); it.hasNext(); ) {
            Customer c = it.next();
            try {
                c.tick();
            } catch (RuntimeException e) {
                plugin.getLogger().warning("Customer " + c.name() + " got confused: " + e);
                c.finishNow();
            }
            if (c.gone()) it.remove();
        }
        if (clock % 20 == 0) {
            for (Shop shop : List.copyOf(plugin.data().all())) {
                try {
                    maybeSend(shop);
                } catch (RuntimeException e) {
                    plugin.getLogger().warning("Could not send a customer to " + shop.name() + ": " + e);
                }
            }
        }
    }

    private void maybeSend(Shop shop) {
        if (!shop.open()) return;
        long due = nextArrival.computeIfAbsent(shop.id(), k -> clock + randomGap());
        if (clock < due) return;
        if (count(shop) >= plugin.settings().maxAtOnce()) {
            nextArrival.put(shop.id(), clock + 20L * 5);
            return;
        }
        String problem = whyNot(shop);
        if (problem != null) {
            nextArrival.put(shop.id(), clock + 20L * 10);
            return;
        }
        send(shop, false);
        nextArrival.put(shop.id(), clock + randomGap());
    }

    private long randomGap() {
        var s = plugin.settings();
        int seconds = s.minSeconds() + ThreadLocalRandom.current().nextInt(s.maxSeconds() - s.minSeconds() + 1);
        return 20L * seconds;
    }

    /** Why no customer can come right now, or null if one can. */
    String whyNot(Shop shop) {
        Location door = ShopperyPlugin.location(shop.door());
        if (door == null) return "This shop has no door yet. Stand where customers should come in and use <white>/shop door</white>.";
        World world = door.getWorld();
        if (plugin.worldDisabled(world)) return "Shops are turned off in this world.";
        if (!world.isChunkLoaded(door.getBlockX() >> 4, door.getBlockZ() >> 4)) return "Nobody's nearby, so the shop's sleeping.";
        if (shop.register() == null) return "Customers need somewhere to pay. Look at a chest or barrel and use <white>/shop register</white>.";
        Block register = ShopperyPlugin.block(shop.register());
        if (register == null || !world.isChunkLoaded(register.getX() >> 4, register.getZ() >> 4)) return "The register isn't loaded.";
        int range = plugin.settings().playerRange();
        if (range > 0) {
            boolean someone = false;
            Location middle = new Location(world, shop.box().centerX() + 0.5, shop.centerY(), shop.box().centerZ() + 0.5);
            for (Player player : world.getPlayers()) {
                if (player.getLocation().distanceSquared(middle) <= (double) range * range) {
                    someone = true;
                    break;
                }
            }
            if (!someone) return "Customers only come while someone's within " + range + " blocks.";
        }
        if (Stock.stocked(shop, world).isEmpty()) return "There's nothing on the shelves! Put things in a shelf, chest or barrel inside the shop.";
        return null;
    }

    /** Sends one customer now. Returns them, or null if they couldn't come. */
    Customer send(Shop shop, boolean eager) {
        Location door = ShopperyPlugin.location(shop.door());
        if (door == null) return null;
        Customer c = new Customer(plugin, shop, door, eager);
        active.add(c);
        return c;
    }

    /** The shop just opened: the first customer turns up soon. */
    void opened(Shop shop) {
        nextArrival.put(shop.id(), clock + 20L * (4 + ThreadLocalRandom.current().nextInt(8)));
    }

    void closed(Shop shop) {
        nextArrival.remove(shop.id());
        for (Customer c : active) if (c.shop() == shop) c.shopClosed();
    }

    /** The shop was deleted: everyone settles up and goes. */
    void removed(Shop shop) {
        nextArrival.remove(shop.id());
        for (Customer c : active) if (c.shop() == shop) c.finishNow();
        active.removeIf(Customer::gone);
    }

    void renamed(String oldId, Shop shop) {
        Long due = nextArrival.remove(oldId);
        if (due != null) nextArrival.put(shop.id(), due);
    }

    /** Plugin stopping: everyone carrying something pays, then they all go. */
    void stopAll() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (Customer c : active) c.finishNow();
        active.clear();
    }
}
