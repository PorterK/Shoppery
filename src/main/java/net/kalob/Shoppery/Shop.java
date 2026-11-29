package net.kalob.Shoppery;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One player-built shop: the area it covers, where customers come in, the
 * register they pay at, the price tags, who can stock it, and its sales history.
 * Plain data (no Bukkit objects) so it can be saved and unit tested easily.
 */
public final class Shop {

    /** A block position. */
    public record Pos(String world, int x, int y, int z) {
        String key() { return world + "," + x + "," + y + "," + z; }

        static Pos parse(String text) {
            if (text == null) return null;
            String[] p = text.split(",");
            if (p.length != 4) return null;
            try {
                return new Pos(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    /** Where customers appear and leave: a standing spot with a facing. */
    public record Spot(String world, double x, double y, double z, float yaw) {
        String key() { return world + "," + x + "," + y + "," + z + "," + yaw; }

        static Spot parse(String text) {
            if (text == null) return null;
            String[] p = text.split(",");
            if (p.length != 5) return null;
            try {
                return new Spot(p[0], Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                        Float.parseFloat(p[4]));
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    private String id;
    private String name;
    private final UUID owner;
    private String ownerName;
    private final String world;
    private final int centerX, centerY, centerZ;
    private int radius;
    private int down, up;
    private Box box;
    private Pos register;
    private Spot door;
    private boolean open;
    private final Map<String, Price> prices = new LinkedHashMap<>();
    private final Set<UUID> trusted = new LinkedHashSet<>();
    private final Set<Pos> signs = new LinkedHashSet<>();
    private final long[] earned = new long[Resource.values().length];
    private final long[] owed = new long[Resource.values().length];
    private final Map<String, Long> soldByItem = new HashMap<>();
    private long sold;
    private long customers;
    private boolean dirty = true;

    public Shop(String name, UUID owner, String ownerName, String world, int centerX, int centerY, int centerZ,
                int radius, int down, int up) {
        this.id = idFor(name);
        this.name = name;
        this.owner = owner;
        this.ownerName = ownerName;
        this.world = world;
        this.centerX = centerX;
        this.centerY = centerY;
        this.centerZ = centerZ;
        this.down = down;
        this.up = up;
        setRadius(radius);
    }

    /** Shop names are matched ignoring case and spacing: "Kendra's Corner" -> "kendrascorner". */
    public static String idFor(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    // ---- identity & area ------------------------------------------------------------------

    public String id() { return id; }

    public String name() { return name; }

    /** Renames the shop (its id follows the name; use {@link ShopData#rename} so it's re-filed). */
    void setName(String name) {
        this.name = name;
        this.id = idFor(name);
        dirty = true;
    }

    public UUID owner() { return owner; }

    public String ownerName() { return ownerName; }

    public void setOwnerName(String ownerName) {
        if (!ownerName.equals(this.ownerName)) {
            this.ownerName = ownerName;
            dirty = true;
        }
    }

    public String world() { return world; }

    public int centerX() { return centerX; }

    public int centerY() { return centerY; }

    public int centerZ() { return centerZ; }

    public int radius() { return radius; }

    public int down() { return down; }

    public int up() { return up; }

    public Box box() { return box; }

    /** The box this shop would cover with a different radius (for overlap checks before resizing). */
    public Box boxWithRadius(int r) {
        return Box.around(world, centerX, centerY, centerZ, r, down, up);
    }

    public void setRadius(int radius) {
        this.radius = Math.max(1, radius);
        this.box = boxWithRadius(this.radius);
        dirty = true;
    }

    public boolean contains(Pos pos) {
        return pos != null && box.contains(pos.world(), pos.x(), pos.y(), pos.z());
    }

    // ---- people ---------------------------------------------------------------------------

    /** The owner and anyone they've trusted can stock shelves and flip the sign. */
    public boolean canManage(UUID player) {
        return owner.equals(player) || trusted.contains(player);
    }

    public Set<UUID> trusted() { return Collections.unmodifiableSet(trusted); }

    public boolean trust(UUID player) {
        boolean added = !owner.equals(player) && trusted.add(player);
        if (added) dirty = true;
        return added;
    }

    public boolean untrust(UUID player) {
        boolean removed = trusted.remove(player);
        if (removed) dirty = true;
        return removed;
    }

    // ---- fixtures -------------------------------------------------------------------------

    public Pos register() { return register; }

    public void setRegister(Pos register) {
        this.register = register;
        dirty = true;
    }

    public Spot door() { return door; }

    public void setDoor(Spot door) {
        this.door = door;
        dirty = true;
    }

    public boolean open() { return open; }

    public void setOpen(boolean open) {
        this.open = open;
        dirty = true;
    }

    public Set<Pos> signs() { return Collections.unmodifiableSet(signs); }

    public void addSign(Pos pos) {
        if (signs.add(pos)) dirty = true;
    }

    public void removeSign(Pos pos) {
        if (signs.remove(pos)) dirty = true;
    }

    // ---- prices ---------------------------------------------------------------------------

    /** The owner's price for this material, or null if it uses the automatic price. */
    public Price price(String material) { return prices.get(material); }

    public Map<String, Price> prices() { return Collections.unmodifiableMap(prices); }

    public void setPrice(String material, Price price) {
        if (price == null) prices.remove(material);
        else prices.put(material, price);
        dirty = true;
    }

    // ---- takings --------------------------------------------------------------------------

    /** Records a sale. {@code owedAmount} is the part of the payment that didn't fit in the register. */
    public void recordSale(String material, int quantity, Resource resource, long total, long owedAmount) {
        sold += quantity;
        soldByItem.merge(material, (long) quantity, Long::sum);
        earned[resource.ordinal()] += total;
        if (owedAmount > 0) owed[resource.ordinal()] += owedAmount;
        dirty = true;
    }

    public void countCustomer() {
        customers++;
        dirty = true;
    }

    public long sold() { return sold; }

    public long customers() { return customers; }

    public long earned(Resource resource) { return earned[resource.ordinal()]; }

    public long owed(Resource resource) { return owed[resource.ordinal()]; }

    public boolean owesAnything() {
        for (long o : owed) if (o > 0) return true;
        return false;
    }

    /** Takes some of the owed pile (after it's been handed over). */
    public void reduceOwed(Resource resource, long amount) {
        owed[resource.ordinal()] = Math.max(0, owed[resource.ordinal()] - amount);
        dirty = true;
    }

    public Map<String, Long> soldByItem() { return Collections.unmodifiableMap(soldByItem); }

    /** Best sellers, most first. */
    public List<Map.Entry<String, Long>> bestSellers(int limit) {
        List<Map.Entry<String, Long>> list = new ArrayList<>(soldByItem.entrySet());
        list.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        return list.subList(0, Math.min(limit, list.size()));
    }

    // ---- saving ---------------------------------------------------------------------------

    boolean dirty() { return dirty; }

    void markClean() { dirty = false; }

    void loadStats(long sold, long customers, long[] earned, long[] owed, Map<String, Long> byItem) {
        this.sold = sold;
        this.customers = customers;
        System.arraycopy(earned, 0, this.earned, 0, this.earned.length);
        System.arraycopy(owed, 0, this.owed, 0, this.owed.length);
        soldByItem.clear();
        soldByItem.putAll(byItem);
    }
}
