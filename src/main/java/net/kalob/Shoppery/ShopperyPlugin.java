package net.kalob.Shoppery;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Shoppery: build a cozy shop, stock its shelves, chests and barrels with anything
 * you like, open it up, and villager customers wander in, browse, pick things up
 * and pay for them in real resources at your register.
 */
public final class ShopperyPlugin extends JavaPlugin {

    private final ShopData data = new ShopData();
    private final Map<String, Price> priceOverrides = new HashMap<>();
    private final Set<String> disabledWorlds = new HashSet<>();
    private Customers customers;
    private NamespacedKey customerKey;
    private Settings settings = Settings.defaults();

    /** Everything from config.yml. */
    record Settings(int defaultRadius, int maxRadius, int depthBelow, int heightAbove, int maxShops,
                    int minSeconds, int maxSeconds, int maxAtOnce, double buyChance,
                    int browseMin, int browseMax, double walkSpeed, int playerRange, int maxItems,
                    boolean announceSales) {
        static Settings defaults() {
            return new Settings(8, 16, 2, 6, 3, 25, 90, 3, 0.3, 3, 7, 0.11, 48, 2, true);
        }
    }

    @Override
    public void onEnable() {
        customerKey = new NamespacedKey(this, "customer");
        saveDefaultConfig();
        reload();
        try {
            for (String warning : data.load(dataFile())) getLogger().warning(warning);
        } catch (Exception e) {
            getLogger().severe("Could not read data.yml (" + e + "). Keeping a copy and starting fresh.");
            File broken = new File(getDataFolder(), "data.yml.broken-" + System.currentTimeMillis());
            if (!dataFile().renameTo(broken)) getLogger().severe("Could not back up data.yml either!");
        }

        customers = new Customers(this);
        getServer().getPluginManager().registerEvents(new ShopListener(this), this);

        PluginCommand command = getCommand("shop");
        if (command != null) {
            ShopCommand handler = new ShopCommand(this);
            command.setExecutor(handler);
            command.setTabCompleter(handler);
        }

        customers.start();
        Bukkit.getScheduler().runTaskTimer(this, () -> save(true), 20L * 60, 20L * 60);
        Bukkit.getScheduler().runTask(this, () -> {
            for (Shop shop : data.all()) updateSigns(shop);
        });

        if (Boolean.getBoolean(SelfTest.PROPERTY)) {
            getLogger().warning("Self-test mode enabled: the server will shut down when the test finishes.");
            new SelfTest(this).start();
        }
    }

    @Override
    public void onDisable() {
        if (customers != null) customers.stopAll();
        save(false);
    }

    public void reload() {
        reloadConfig();
        var c = getConfig();
        int maxRadius = clamp(c.getInt("shop.max-radius", 16), 2, 48);
        int minSeconds = clamp(c.getInt("customers.min-seconds-between", 25), 3, 3600);
        int browseMin = clamp(c.getInt("customers.browse-seconds-min", 3), 1, 60);
        settings = new Settings(
                clamp(c.getInt("shop.default-radius", 8), 2, maxRadius),
                maxRadius,
                clamp(c.getInt("shop.depth-below", 2), 0, 16),
                clamp(c.getInt("shop.height-above", 6), 2, 32),
                clamp(c.getInt("shop.max-shops-per-player", 3), 0, 100),
                minSeconds,
                clamp(c.getInt("customers.max-seconds-between", 90), minSeconds, 7200),
                clamp(c.getInt("customers.max-at-once", 3), 1, 12),
                Math.max(0.01, Math.min(1.0, c.getDouble("customers.buy-chance", 0.3))),
                browseMin,
                clamp(c.getInt("customers.browse-seconds-max", 7), browseMin, 120),
                Math.max(0.04, Math.min(0.4, c.getDouble("customers.walk-speed", 0.11))),
                clamp(c.getInt("customers.need-player-within", 48), 0, 512),
                clamp(c.getInt("customers.max-items-per-customer", 2), 1, 10),
                c.getBoolean("announce-sales", true));
        priceOverrides.clear();
        ConfigurationSection prices = c.getConfigurationSection("prices");
        if (prices != null) {
            for (String key : prices.getKeys(false)) {
                Material material = Material.matchMaterial(key);
                Price price = Price.parse(prices.getString(key));
                if (material == null || price == null) {
                    getLogger().warning("Ignoring price '" + key + ": " + prices.getString(key) + "' (try e.g. COOKED_SALMON: 2 iron)");
                } else {
                    priceOverrides.put(material.name(), price);
                }
            }
        }
        disabledWorlds.clear();
        for (String world : c.getStringList("disabled-worlds")) disabledWorlds.add(world.toLowerCase(Locale.ROOT));
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // ---- shops -------------------------------------------------------------------------------

    ShopData data() { return data; }

    Customers customers() { return customers; }

    Settings settings() { return settings; }

    NamespacedKey customerKey() { return customerKey; }

    boolean worldDisabled(World world) {
        return world != null && disabledWorlds.contains(world.getName().toLowerCase(Locale.ROOT));
    }

    /** The shop covering this block, or null. */
    Shop shopAt(Location location) {
        if (location == null || location.getWorld() == null) return null;
        String world = location.getWorld().getName();
        for (Shop shop : data.all()) {
            if (shop.box().contains(world, location.getBlockX(), location.getBlockY(), location.getBlockZ())) return shop;
        }
        return null;
    }

    Shop shopAt(Block block) {
        return block == null ? null : shopAt(block.getLocation());
    }

    static Shop.Pos pos(Block block) {
        return new Shop.Pos(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
    }

    static Block block(Shop.Pos pos) {
        if (pos == null) return null;
        World world = Bukkit.getWorld(pos.world());
        return world == null ? null : world.getBlockAt(pos.x(), pos.y(), pos.z());
    }

    static Location location(Shop.Spot spot) {
        if (spot == null) return null;
        World world = Bukkit.getWorld(spot.world());
        return world == null ? null : new Location(world, spot.x(), spot.y(), spot.z(), spot.yaw(), 0f);
    }

    static Shop.Spot spot(Location location) {
        return new Shop.Spot(location.getWorld().getName(), round(location.getX()), round(location.getY()),
                round(location.getZ()), Math.round(location.getYaw()));
    }

    private static double round(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    /** Whether this player may stock, price and open/close the shop. */
    boolean canManage(CommandSender sender, Shop shop) {
        if (sender.hasPermission("shoppery.admin")) return true;
        return sender instanceof Player p && shop.canManage(p.getUniqueId());
    }

    boolean isRegister(Shop shop, Block block) {
        return shop.register() != null && shop.register().equals(pos(block));
    }

    /** Whether this block holds stock customers can buy (chest, barrel or shelf). */
    static boolean isFixture(Block block) {
        BlockState state = block.getState(false);
        return Stock.inventoryOf(state) != null;
    }

    // ---- prices ------------------------------------------------------------------------------

    /** What one of this item is worth, in points. */
    long value(ItemStack item) {
        Material m = item.getType();
        int levels = 0;
        for (int level : item.getEnchantments().values()) levels += level;
        if (item.getItemMeta() instanceof EnchantmentStorageMeta stored) {
            for (Map.Entry<Enchantment, Integer> e : stored.getStoredEnchants().entrySet()) levels += e.getValue();
        }
        return Pricing.basePoints(m.name(), m.isEdible(), m.isBlock(), levels);
    }

    /** The shop's own price for this item, else the server's, else an automatic one. */
    Price priceOf(Shop shop, ItemStack item) {
        String material = item.getType().name();
        Price own = shop.price(material);
        if (own != null) return own;
        Price server = priceOverrides.get(material);
        if (server != null) return server;
        return Pricing.defaultPrice(value(item));
    }

    /** Whether the price shown is a set one (rather than automatic). */
    boolean hasSetPrice(Shop shop, Material material) {
        return shop.price(material.name()) != null || priceOverrides.containsKey(material.name());
    }

    double demand(Shop shop, ItemStack item) {
        return Pricing.demand(value(item), item.getType().isEdible(), priceOf(shop, item));
    }

    // ---- the register ------------------------------------------------------------------------

    /**
     * Puts a payment into the shop's register. Whatever doesn't fit (register full,
     * broken or not set) goes on the shop's tab for {@code /shop collect}. Returns how much went on the tab.
     */
    long deposit(Shop shop, Resource resource, long amount) {
        long left = amount;
        Block register = block(shop.register());
        if (register != null && register.getWorld().isChunkLoaded(register.getX() >> 4, register.getZ() >> 4)) {
            Inventory inventory = Stock.inventoryOf(register.getState(false));
            Material material = Material.matchMaterial(resource.material());
            if (inventory != null && material != null) {
                while (left > 0) {
                    int chunk = (int) Math.min(left, material.getMaxStackSize());
                    Map<Integer, ItemStack> rest = inventory.addItem(new ItemStack(material, chunk));
                    int didnt = 0;
                    for (ItemStack r : rest.values()) didnt += r.getAmount();
                    left -= chunk - didnt;
                    if (didnt > 0) break;
                }
            }
        }
        return left;
    }

    /** Hands the shop's tab (payments that didn't fit in the register) to a player. */
    long collect(Shop shop, Player player) {
        long given = 0;
        for (Resource resource : Resource.values()) {
            long owed = shop.owed(resource);
            Material material = Material.matchMaterial(resource.material());
            if (owed <= 0 || material == null) continue;
            long handed = 0;
            while (handed < owed) {
                int chunk = (int) Math.min(owed - handed, material.getMaxStackSize());
                Map<Integer, ItemStack> rest = player.getInventory().addItem(new ItemStack(material, chunk));
                int didnt = 0;
                for (ItemStack r : rest.values()) didnt += r.getAmount();
                handed += chunk - didnt;
                if (didnt > 0) break;
            }
            shop.reduceOwed(resource, handed);
            given += handed;
        }
        return given;
    }

    // ---- signs -------------------------------------------------------------------------------

    /** Redraws every OPEN/CLOSED sign of a shop (and forgets signs that were removed). */
    void updateSigns(Shop shop) {
        for (Shop.Pos pos : List.copyOf(shop.signs())) {
            Block block = block(pos);
            if (block == null || !block.getWorld().isChunkLoaded(pos.x() >> 4, pos.z() >> 4)) continue;
            if (!(block.getState() instanceof Sign sign)) {
                shop.removeSign(pos);
                continue;
            }
            for (Side side : Side.values()) writeSign(sign.getSide(side), shop);
            sign.setWaxed(true);
            sign.update(true, false);
        }
    }

    static void writeSign(SignSide side, Shop shop) {
        side.line(0, Text.mm("<#c0587e><bold>✿ Shop ✿"));
        side.line(1, Text.mm("<black>" + Text.esc(shop.name())));
        side.line(2, Text.mm(shop.open() ? "<dark_green><bold>OPEN" : "<dark_red><bold>CLOSED"));
        side.line(3, Text.mm(shop.open() ? "<gray>Come on in!" : "<gray>See you soon!"));
    }

    /** Opens or closes a shop, updates its signs and sends any customers home. */
    void setOpen(Shop shop, boolean open) {
        shop.setOpen(open);
        updateSigns(shop);
        if (customers != null) {
            if (open) customers.opened(shop);
            else customers.closed(shop);
        }
    }

    // ---- messages ----------------------------------------------------------------------------

    void tell(CommandSender sender, String miniMessage) {
        sender.sendMessage(Text.mm(Text.PREFIX + miniMessage));
    }

    /** A message for the shop owner, if they're online. */
    void tellOwner(Shop shop, String miniMessage) {
        Player owner = Bukkit.getPlayer(shop.owner());
        if (owner != null) tell(owner, miniMessage);
    }

    static void sound(World world, Location at, String key, float volume, float pitch) {
        world.playSound(Sound.sound(Key.key(key), Sound.Source.NEUTRAL, volume, pitch), at.getX(), at.getY(), at.getZ());
    }

    String nameOf(UUID player) {
        OfflinePlayer p = Bukkit.getOfflinePlayer(player);
        return p.getName() == null ? player.toString().substring(0, 8) : p.getName();
    }

    Component text(String miniMessage) { return Text.mm(miniMessage); }

    // ---- persistence -------------------------------------------------------------------------

    File dataFile() { return new File(getDataFolder(), "data.yml"); }

    void save(boolean async) {
        if (!data.dirty()) return;
        String contents = data.saveToString();
        data.markClean();
        File file = dataFile();
        Runnable write = () -> {
            try {
                ShopData.write(file, contents);
            } catch (IOException e) {
                getLogger().severe("Could not save data.yml: " + e);
            }
        };
        if (async && isEnabled()) Bukkit.getScheduler().runTaskAsynchronously(this, write);
        else write.run();
    }
}
