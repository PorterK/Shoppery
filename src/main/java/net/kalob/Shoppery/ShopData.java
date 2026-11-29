package net.kalob.Shoppery;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Every shop, saved in {@code plugins/Shoppery/data.yml}. */
final class ShopData {

    private final Map<String, Shop> shops = new LinkedHashMap<>();
    private boolean dirty;

    Collection<Shop> all() { return Collections.unmodifiableCollection(shops.values()); }

    Shop get(String nameOrId) {
        return nameOrId == null ? null : shops.get(Shop.idFor(nameOrId));
    }

    void add(Shop shop) {
        shops.put(shop.id(), shop);
        dirty = true;
    }

    /** Re-files a shop after a rename (its id comes from its name). */
    void rename(Shop shop, String newName) {
        shops.remove(shop.id());
        shop.setName(newName);
        shops.put(shop.id(), shop);
        dirty = true;
    }

    void remove(Shop shop) {
        shops.remove(shop.id());
        dirty = true;
    }

    List<Shop> ownedBy(UUID owner) {
        List<Shop> list = new ArrayList<>();
        for (Shop shop : shops.values()) if (shop.owner().equals(owner)) list.add(shop);
        return list;
    }

    boolean dirty() {
        if (dirty) return true;
        for (Shop shop : shops.values()) if (shop.dirty()) return true;
        return false;
    }

    void markClean() {
        dirty = false;
        for (Shop shop : shops.values()) shop.markClean();
    }

    // ---- yaml -----------------------------------------------------------------------------

    String saveToString() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("version", 1);
        for (Shop shop : shops.values()) {
            String b = "shops." + shop.id() + ".";
            yaml.set(b + "name", shop.name());
            yaml.set(b + "owner", shop.owner().toString());
            yaml.set(b + "owner-name", shop.ownerName());
            yaml.set(b + "world", shop.world());
            yaml.set(b + "center", shop.centerX() + "," + shop.centerY() + "," + shop.centerZ());
            yaml.set(b + "radius", shop.radius());
            yaml.set(b + "down", shop.down());
            yaml.set(b + "up", shop.up());
            yaml.set(b + "open", shop.open());
            if (shop.register() != null) yaml.set(b + "register", shop.register().key());
            if (shop.door() != null) yaml.set(b + "door", shop.door().key());
            List<String> signs = new ArrayList<>();
            for (Shop.Pos pos : shop.signs()) signs.add(pos.key());
            yaml.set(b + "signs", signs);
            List<String> trusted = new ArrayList<>();
            for (UUID id : shop.trusted()) trusted.add(id.toString());
            yaml.set(b + "trusted", trusted);
            shop.prices().forEach((material, price) -> yaml.set(b + "prices." + material, price.key()));
            yaml.set(b + "stats.sold", shop.sold());
            yaml.set(b + "stats.customers", shop.customers());
            for (Resource r : Resource.values()) {
                if (shop.earned(r) > 0) yaml.set(b + "stats.earned." + r.key(), shop.earned(r));
                if (shop.owed(r) > 0) yaml.set(b + "owed." + r.key(), shop.owed(r));
            }
            shop.soldByItem().forEach((material, count) -> yaml.set(b + "stats.items." + material, count));
        }
        return yaml.saveToString();
    }

    /** Loads shops; bad entries are skipped and returned as warnings. */
    List<String> loadFromString(String contents) throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(contents);
        shops.clear();
        List<String> warnings = new ArrayList<>();
        ConfigurationSection section = yaml.getConfigurationSection("shops");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                ConfigurationSection s = section.getConfigurationSection(key);
                if (s == null) continue;
                try {
                    Shop shop = read(s);
                    shops.put(shop.id(), shop);
                } catch (RuntimeException e) {
                    warnings.add("Skipping shop '" + key + "': " + e.getMessage());
                }
            }
        }
        markClean();
        return warnings;
    }

    private static Shop read(ConfigurationSection s) {
        String name = s.getString("name");
        if (name == null || Shop.idFor(name).isEmpty()) throw new IllegalArgumentException("no name");
        UUID owner = UUID.fromString(s.getString("owner", ""));
        String world = s.getString("world");
        if (world == null) throw new IllegalArgumentException("no world");
        String[] c = s.getString("center", "").split(",");
        if (c.length != 3) throw new IllegalArgumentException("bad center");
        Shop shop = new Shop(name, owner, s.getString("owner-name", "?"), world,
                Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2]),
                s.getInt("radius", 8), s.getInt("down", 2), s.getInt("up", 6));
        shop.setOpen(s.getBoolean("open", false));
        shop.setRegister(Shop.Pos.parse(s.getString("register")));
        shop.setDoor(Shop.Spot.parse(s.getString("door")));
        for (String sign : s.getStringList("signs")) {
            Shop.Pos pos = Shop.Pos.parse(sign);
            if (pos != null) shop.addSign(pos);
        }
        for (String id : s.getStringList("trusted")) {
            try {
                shop.trust(UUID.fromString(id));
            } catch (IllegalArgumentException ignored) {
                // skip
            }
        }
        ConfigurationSection prices = s.getConfigurationSection("prices");
        if (prices != null) {
            for (String material : prices.getKeys(false)) {
                Price price = Price.parse(prices.getString(material));
                if (price != null) shop.setPrice(material, price);
            }
        }
        long[] earned = new long[Resource.values().length];
        long[] owed = new long[Resource.values().length];
        for (Resource r : Resource.values()) {
            earned[r.ordinal()] = Math.max(0, s.getLong("stats.earned." + r.key(), 0));
            owed[r.ordinal()] = Math.max(0, s.getLong("owed." + r.key(), 0));
        }
        Map<String, Long> byItem = new HashMap<>();
        ConfigurationSection items = s.getConfigurationSection("stats.items");
        if (items != null) for (String material : items.getKeys(false)) byItem.put(material, items.getLong(material));
        shop.loadStats(s.getLong("stats.sold", 0), s.getLong("stats.customers", 0), earned, owed, byItem);
        return shop;
    }

    List<String> load(File file) throws IOException, InvalidConfigurationException {
        if (!file.exists()) return List.of();
        return loadFromString(Files.readString(file.toPath(), StandardCharsets.UTF_8));
    }

    /** Writes atomically (temp file, then move) so a crash mid-save can't wipe the shops. */
    static void write(File file, String contents) throws IOException {
        Path target = file.toPath();
        Files.createDirectories(target.getParent());
        Path temp = target.resolveSibling(file.getName() + ".tmp");
        Files.writeString(temp, contents, StandardCharsets.UTF_8);
        try {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException atomicFailed) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
