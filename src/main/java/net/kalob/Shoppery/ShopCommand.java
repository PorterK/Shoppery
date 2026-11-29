package net.kalob.Shoppery;

import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

final class ShopCommand implements TabExecutor {

    private static final List<String> SUBS = List.of("help", "create", "open", "close", "register", "door", "price",
            "prices", "stock", "stats", "collect", "invite", "show", "size", "trust", "untrust", "rename", "info",
            "list", "delete", "reload");

    private final ShopperyPlugin plugin;
    private final Map<UUID, Long> deleteConfirm = new LinkedHashMap<>();

    ShopCommand(ShopperyPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        String[] rest = args.length == 0 ? new String[0] : Arrays.copyOfRange(args, 1, args.length);
        if (sub.equals("reload")) {
            if (!sender.hasPermission("shoppery.admin")) return deny(sender);
            plugin.reload();
            plugin.tell(sender, "<green>Config reloaded.");
            return true;
        }
        if (sub.equals("list")) return list(sender);
        if (sub.equals("help") || !SUBS.contains(sub)) return help(sender);
        if (!(sender instanceof Player player)) {
            plugin.tell(sender, "<red>Only players can run that.");
            return true;
        }
        if (!player.hasPermission("shoppery.use")) return deny(sender);
        switch (sub) {
            case "create" -> create(player, String.join(" ", rest).trim());
            case "open" -> openClose(player, rest, true);
            case "close" -> openClose(player, rest, false);
            case "register" -> register(player);
            case "door" -> door(player);
            case "price" -> price(player, rest);
            case "prices", "stock" -> prices(player, rest);
            case "stats", "info" -> stats(player, rest);
            case "collect" -> collect(player, rest);
            case "invite" -> invite(player, rest);
            case "show" -> show(player, rest);
            case "size" -> size(player, rest);
            case "trust" -> trust(player, rest, true);
            case "untrust" -> trust(player, rest, false);
            case "rename" -> rename(player, String.join(" ", rest).trim());
            case "delete" -> delete(player, rest);
            default -> help(sender);
        }
        return true;
    }

    private boolean deny(CommandSender sender) {
        plugin.tell(sender, "<red>You don't have permission to do that.");
        return true;
    }

    private boolean help(CommandSender sender) {
        plugin.tell(sender, "<white>Run your own little shop! Villagers come in, browse, and pay in resources.");
        String[][] lines = {
                {"/shop create <name>", "make a shop around where you're standing"},
                {"/shop door", "customers come in and leave here (where you stand)"},
                {"/shop register", "the chest or barrel you're looking at collects payments"},
                {"/shop open | close", "open or close (or hang a sign that says [Shop])"},
                {"/shop price <amount> <resource>", "price tag for the item in your hand, e.g. 3 iron"},
                {"/shop prices", "what's on your shelves and what it costs"},
                {"/shop stats", "sales, takings and best sellers"},
                {"/shop invite", "call a customer in right now"},
                {"/shop show", "outline your shop with particles"},
                {"/shop size <radius>", "make the shop bigger or smaller"},
                {"/shop trust <player>", "let someone help stock the shop"},
                {"/shop collect", "pick up payments that didn't fit in the register"},
                {"/shop rename <name> | delete", ""}};
        for (String[] l : lines) {
            sender.sendMessage(Text.mm(" <#f4a7b9>" + l[0] + "</#f4a7b9>" + (l[1].isEmpty() ? "" : " <dark_gray>-</dark_gray> <gray>" + l[1])));
        }
        sender.sendMessage(Text.mm(" <gray>Resources: copper, iron, gold, emerald, diamond, netherite."));
        return true;
    }

    // ---- finding the shop ---------------------------------------------------------------------

    /**
     * The shop a command is about: the one named, else the one they're standing in,
     * else their only shop. Tells them what's wrong and returns null if it can't tell.
     */
    private Shop target(Player player, String[] args, boolean manage) {
        Shop shop = null;
        if (args.length > 0) {
            shop = plugin.data().get(String.join(" ", args));
            if (shop == null) {
                plugin.tell(player, "<red>There's no shop called <white>" + Text.esc(String.join(" ", args)) + "</white>.");
                return null;
            }
        }
        if (shop == null) {
            Shop here = plugin.shopAt(player.getLocation());
            if (here != null && (!manage || plugin.canManage(player, here))) shop = here;
        }
        if (shop == null) {
            List<Shop> mine = plugin.data().ownedBy(player.getUniqueId());
            if (mine.size() == 1) shop = mine.getFirst();
            else if (mine.isEmpty()) {
                plugin.tell(player, "<gray>You don't have a shop yet. Stand in the middle of your build and use <white>/shop create <name></white>.");
                return null;
            } else {
                plugin.tell(player, "<gray>You have a few shops, so stand inside the one you mean (or add its name).");
                return null;
            }
        }
        if (manage && !plugin.canManage(player, shop)) {
            plugin.tell(player, "<red>That's not your shop.");
            return null;
        }
        return shop;
    }

    // ---- setting up ----------------------------------------------------------------------------

    private void create(Player player, String name) {
        if (name.isEmpty()) {
            plugin.tell(player, "<gray>Give it a name: <white>/shop create Kendra's Cozy Corner");
            return;
        }
        if (name.length() > 32 || Shop.idFor(name).isEmpty()) {
            plugin.tell(player, "<red>Pick a name with some letters in it, up to 32 characters.");
            return;
        }
        if (plugin.worldDisabled(player.getWorld())) {
            plugin.tell(player, "<red>Shops are turned off in this world.");
            return;
        }
        if (plugin.data().get(name) != null) {
            plugin.tell(player, "<red>There's already a shop called that.");
            return;
        }
        var s = plugin.settings();
        if (!player.hasPermission("shoppery.admin") && plugin.data().ownedBy(player.getUniqueId()).size() >= s.maxShops()) {
            plugin.tell(player, "<red>You already have " + s.maxShops() + " shops, which is the limit.");
            return;
        }
        Location at = player.getLocation();
        Shop shop = new Shop(name, player.getUniqueId(), player.getName(), at.getWorld().getName(),
                at.getBlockX(), at.getBlockY(), at.getBlockZ(), s.defaultRadius(), s.depthBelow(), s.heightAbove());
        for (Shop other : plugin.data().all()) {
            if (other.box().overlaps(shop.box())) {
                plugin.tell(player, "<red>That's too close to <white>" + Text.esc(other.name())
                        + "</white>. Move a little further away (shops can't overlap).");
                return;
            }
        }
        shop.setDoor(ShopperyPlugin.spot(at));
        plugin.data().add(shop);
        plugin.save(true);
        int size = shop.box().sizeX();
        plugin.tell(player, "<green>Welcome to <white>" + Text.esc(name) + "</white>! It covers " + size + "×" + size
                + " blocks around you (see it with <white>/shop show</white>).");
        plugin.tell(player, "<gray>Next: <white>1.</white> stand at the entrance and use <white>/shop door</white>, "
                + "<white>2.</white> look at a chest or barrel and use <white>/shop register</white>, "
                + "<white>3.</white> fill shelves, chests and barrels, <white>4.</white> <white>/shop open</white>.");
        outline(player, shop);
    }

    private void door(Player player) {
        Shop shop = target(player, new String[0], true);
        if (shop == null) return;
        Location at = player.getLocation();
        if (!shop.box().near(at.getWorld().getName(), at.getX(), at.getY(), at.getZ(), 6)) {
            plugin.tell(player, "<red>Stand at your shop's entrance (inside it, or just outside) for that.");
            return;
        }
        shop.setDoor(ShopperyPlugin.spot(at));
        plugin.tell(player, "<green>Customers will come in and leave right here.");
        at.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, at.clone().add(0, 1, 0), 12, 0.3, 0.5, 0.3, 0);
    }

    private void register(Player player) {
        Block block = player.getTargetBlockExact(6, FluidCollisionMode.NEVER);
        if (block == null) {
            plugin.tell(player, "<red>Look at the chest or barrel you want as your register.");
            return;
        }
        Shop shop = plugin.shopAt(block);
        if (shop == null) {
            plugin.tell(player, "<red>The register has to be inside your shop.");
            return;
        }
        if (!plugin.canManage(player, shop)) {
            plugin.tell(player, "<red>That's not your shop.");
            return;
        }
        if (Stock.inventoryOf(block.getState(false)) == null || block.getState(false) instanceof org.bukkit.block.Shelf) {
            plugin.tell(player, "<red>The register needs to be a chest or barrel, so payments have somewhere to go.");
            return;
        }
        shop.setRegister(ShopperyPlugin.pos(block));
        plugin.tell(player, "<green>That's your register! Customers pay here, and their resources drop into it. "
                + "<gray>(Anything in it won't be sold.)");
        block.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, block.getLocation().add(0.5, 1.1, 0.5), 12, 0.3, 0.2, 0.3, 0);
        ShopperyPlugin.sound(block.getWorld(), block.getLocation(), "block.note_block.bell", 1f, 2f);
    }

    private void openClose(Player player, String[] args, boolean open) {
        Shop shop = target(player, args, true);
        if (shop == null) return;
        plugin.setOpen(shop, open);
        if (!open) {
            plugin.tell(player, "<yellow><white>" + Text.esc(shop.name()) + "</white> is closed. Anyone browsing will head home.");
            return;
        }
        plugin.tell(player, "<green><white>" + Text.esc(shop.name()) + "</white> is open! Customers will start wandering in.");
        String problem = plugin.customers().whyNot(shop);
        if (problem != null) plugin.tell(player, "<yellow>Heads up: " + problem);
    }

    // ---- prices --------------------------------------------------------------------------------

    private void price(Player player, String[] args) {
        Shop shop = target(player, new String[0], true);
        if (shop == null) return;
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            plugin.tell(player, "<gray>Hold the item you want to price, then e.g. <white>/shop price 3 iron</white>.");
            return;
        }
        String item = Text.itemName(hand.getType().name());
        if (args.length == 0) {
            Price price = plugin.priceOf(shop, hand);
            plugin.tell(player, "<white>" + item + "</white> <gray>sells for</gray> " + price.pretty() + " <gray>each"
                    + (plugin.hasSetPrice(shop, hand.getType()) ? "." : " (automatic price).") + "</gray>");
            return;
        }
        String joined = String.join(" ", args).toLowerCase(Locale.ROOT);
        if (joined.equals("auto") || joined.equals("reset")) {
            shop.setPrice(hand.getType().name(), null);
            plugin.tell(player, "<green>" + item + " is back to its automatic price: " + plugin.priceOf(shop, hand).pretty() + "<green>.");
            return;
        }
        Price price = Price.parse(joined);
        if (price == null) {
            plugin.tell(player, "<red>Try something like <white>/shop price 3 iron</white> or <white>/shop price 1 diamond</white>. "
                    + "<gray>(copper, iron, gold, emerald, diamond, netherite)");
            return;
        }
        shop.setPrice(hand.getType().name(), price);
        long worth = plugin.value(hand);
        double ratio = (double) price.points() / Math.max(1, worth);
        String hint = ratio > 2.5 ? " <yellow>That's pricey, so it may sit on the shelf a while."
                : ratio < 0.5 ? " <aqua>A bargain! It'll fly off the shelf." : "";
        plugin.tell(player, "<green>" + item + " now sells for " + price.pretty() + "<green> each." + hint);
    }

    private void prices(Player player, String[] args) {
        Shop shop = target(player, args, false);
        if (shop == null) return;
        World world = Bukkit.getWorld(shop.world());
        if (world == null) return;
        Map<Material, Integer> counts = new LinkedHashMap<>();
        Map<Material, ItemStack> samples = new LinkedHashMap<>();
        for (Stock.Fixture f : Stock.fixtures(shop, world)) {
            for (ItemStack item : f.inventory().getContents()) {
                if (item == null || item.getType().isAir()) continue;
                counts.merge(item.getType(), item.getAmount(), Integer::sum);
                samples.putIfAbsent(item.getType(), item);
            }
        }
        if (counts.isEmpty()) {
            plugin.tell(player, "<gray>The shelves are empty! Put things in shelves, chests or barrels inside the shop.");
            return;
        }
        plugin.tell(player, "<white>On the shelves at " + Text.esc(shop.name()) + ":");
        int shown = 0;
        for (Map.Entry<Material, Integer> e : counts.entrySet()) {
            if (shown++ >= 20) {
                player.sendMessage(Text.mm(" <gray>...and " + (counts.size() - 20) + " more."));
                break;
            }
            ItemStack sample = samples.get(e.getKey());
            Price price = plugin.priceOf(shop, sample);
            player.sendMessage(Text.mm(" <white>" + Text.itemName(e.getKey().name()) + "</white> <gray>×" + e.getValue()
                    + "</gray> <dark_gray>-</dark_gray> " + price.pretty()
                    + (plugin.hasSetPrice(shop, e.getKey()) ? "" : " <dark_gray>(auto)")));
        }
    }

    // ---- running the shop ------------------------------------------------------------------------

    private void stats(Player player, String[] args) {
        Shop shop = target(player, args, false);
        if (shop == null) return;
        plugin.tell(player, "<white>" + Text.esc(shop.name()) + "</white> <gray>by " + Text.esc(shop.ownerName()) + " is</gray> "
                + (shop.open() ? "<green>open" : "<red>closed"));
        player.sendMessage(Text.mm(" <gray>Customers so far: <white>" + shop.customers() + "</white>, items sold: <white>" + shop.sold()));
        StringBuilder takings = new StringBuilder();
        for (Resource r : Resource.values()) {
            if (shop.earned(r) <= 0) continue;
            if (!takings.isEmpty()) takings.append("<gray>, ");
            takings.append(r.color()).append(shop.earned(r)).append(' ').append(r.label()).append("</color>");
        }
        player.sendMessage(Text.mm(" <gray>Takings: " + (takings.isEmpty() ? "<white>nothing yet" : takings.toString())));
        var best = shop.bestSellers(3);
        if (!best.isEmpty()) {
            StringBuilder b = new StringBuilder();
            for (var e : best) {
                if (!b.isEmpty()) b.append("<gray>, ");
                b.append("<white>").append(Text.itemName(e.getKey())).append(" <gray>(").append(e.getValue()).append(")");
            }
            player.sendMessage(Text.mm(" <gray>Best sellers: " + b));
        }
        player.sendMessage(Text.mm(" <gray>Register: " + (shop.register() == null ? "<red>not set" : "<white>"
                + shop.register().x() + ", " + shop.register().y() + ", " + shop.register().z())
                + " <dark_gray>|</dark_gray> <gray>Customers here now: <white>" + plugin.customers().count(shop)));
        if (shop.owesAnything()) player.sendMessage(Text.mm(" <yellow>Some payments didn't fit in the register: <white>/shop collect"));
        if (!shop.trusted().isEmpty()) {
            List<String> names = new ArrayList<>();
            for (UUID id : shop.trusted()) names.add(plugin.nameOf(id));
            player.sendMessage(Text.mm(" <gray>Helpers: <white>" + Text.esc(String.join(", ", names))));
        }
        if (shop.open()) {
            String problem = plugin.customers().whyNot(shop);
            if (problem != null) player.sendMessage(Text.mm(" <yellow>" + problem));
        }
    }

    private void collect(Player player, String[] args) {
        Shop shop = target(player, args, true);
        if (shop == null) return;
        if (!shop.owesAnything()) {
            plugin.tell(player, "<gray>Nothing to collect. Every payment made it into the register.");
            return;
        }
        long given = plugin.collect(shop, player);
        if (given == 0) plugin.tell(player, "<red>Your inventory's full! Make some room first.");
        else if (shop.owesAnything()) plugin.tell(player, "<yellow>Collected " + given + " items. There's more, so make some room and run it again.");
        else plugin.tell(player, "<green>Collected " + given + " items of payment.");
    }

    private void invite(Player player, String[] args) {
        Shop shop = target(player, args, true);
        if (shop == null) return;
        if (!shop.open()) {
            plugin.tell(player, "<red>Open the shop first: <white>/shop open");
            return;
        }
        String problem = plugin.customers().whyNot(shop);
        if (problem != null && !problem.startsWith("Customers only come")) {
            plugin.tell(player, "<red>" + problem);
            return;
        }
        Customer c = plugin.customers().send(shop, false);
        if (c != null) plugin.tell(player, "<green><white>" + c.name() + "</white> is on the way in!");
    }

    private void show(Player player, String[] args) {
        Shop shop = target(player, args, false);
        if (shop == null) return;
        outline(player, shop);
        plugin.tell(player, "<gray>Showing <white>" + Text.esc(shop.name()) + "</white>'s edges for 10 seconds.");
    }

    /** Draws the shop's floor outline for one player for 10 seconds. */
    private void outline(Player player, Shop shop) {
        World world = Bukkit.getWorld(shop.world());
        if (world == null || !world.equals(player.getWorld())) return;
        Box b = shop.box();
        double y = shop.centerY() + 0.2;
        List<Location> points = new ArrayList<>();
        for (int x = b.minX(); x <= b.maxX() + 1; x++) {
            points.add(new Location(world, x, y, b.minZ()));
            points.add(new Location(world, x, y, b.maxZ() + 1));
        }
        for (int z = b.minZ(); z <= b.maxZ() + 1; z++) {
            points.add(new Location(world, b.minX(), y, z));
            points.add(new Location(world, b.maxX() + 1, y, z));
        }
        Location door = ShopperyPlugin.location(shop.door());
        int[] runs = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!player.isOnline() || runs[0]++ >= 20) {
                task.cancel();
                return;
            }
            for (Location p : points) player.spawnParticle(Particle.HAPPY_VILLAGER, p, 1, 0, 0, 0, 0);
            if (door != null && door.getWorld() == world) player.spawnParticle(Particle.HEART, door.clone().add(0, 1.2, 0), 1, 0, 0, 0, 0);
            Block register = ShopperyPlugin.block(shop.register());
            if (register != null) player.spawnParticle(Particle.WAX_ON, register.getLocation().add(0.5, 1.2, 0.5), 3, 0.2, 0.1, 0.2, 0);
        }, 0L, 10L);
    }

    private void size(Player player, String[] args) {
        Shop shop = target(player, new String[0], true);
        if (shop == null) return;
        int max = plugin.settings().maxRadius();
        if (args.length == 0) {
            plugin.tell(player, "<gray>It reaches <white>" + shop.radius() + "</white> blocks from the middle. "
                    + "Change it with <white>/shop size <2-" + max + "></white>.");
            return;
        }
        int radius;
        try {
            radius = Integer.parseInt(args[0]);
        } catch (NumberFormatException e) {
            plugin.tell(player, "<red>That's not a number.");
            return;
        }
        if (radius < 2 || radius > max) {
            plugin.tell(player, "<red>Pick a size from 2 to " + max + ".");
            return;
        }
        Box next = shop.boxWithRadius(radius);
        for (Shop other : plugin.data().all()) {
            if (other != shop && other.box().overlaps(next)) {
                plugin.tell(player, "<red>That would bump into <white>" + Text.esc(other.name()) + "</white>.");
                return;
            }
        }
        shop.setRadius(radius);
        plugin.tell(player, "<green>The shop now reaches " + radius + " blocks from the middle.");
        outline(player, shop);
    }

    private void trust(Player player, String[] args, boolean add) {
        if (args.length == 0) {
            plugin.tell(player, "<gray>Who? <white>/shop " + (add ? "trust" : "untrust") + " <player>");
            return;
        }
        Shop shop = target(player, Arrays.copyOfRange(args, 1, args.length), false);
        if (shop == null) return;
        if (!shop.owner().equals(player.getUniqueId()) && !player.hasPermission("shoppery.admin")) {
            plugin.tell(player, "<red>Only the owner can choose helpers.");
            return;
        }
        OfflinePlayer other = Bukkit.getOfflinePlayerIfCached(args[0]);
        if (other == null) {
            plugin.tell(player, "<red>I don't know a player called <white>" + Text.esc(args[0]) + "</white>.");
            return;
        }
        if (add) {
            if (shop.trust(other.getUniqueId())) plugin.tell(player, "<green>" + Text.esc(args[0]) + " can now help run " + Text.esc(shop.name()) + ".");
            else plugin.tell(player, "<gray>" + Text.esc(args[0]) + " can already help out.");
        } else {
            if (shop.untrust(other.getUniqueId())) plugin.tell(player, "<yellow>" + Text.esc(args[0]) + " can't help run " + Text.esc(shop.name()) + " any more.");
            else plugin.tell(player, "<gray>" + Text.esc(args[0]) + " wasn't a helper.");
        }
    }

    private void rename(Player player, String name) {
        if (name.isEmpty() || name.length() > 32 || Shop.idFor(name).isEmpty()) {
            plugin.tell(player, "<gray>Usage: <white>/shop rename <new name></white> (up to 32 characters)");
            return;
        }
        Shop shop = target(player, new String[0], true);
        if (shop == null) return;
        Shop clash = plugin.data().get(name);
        if (clash != null && clash != shop) {
            plugin.tell(player, "<red>There's already a shop called that.");
            return;
        }
        String oldId = shop.id();
        plugin.data().rename(shop, name);
        plugin.customers().renamed(oldId, shop);
        plugin.updateSigns(shop);
        plugin.tell(player, "<green>Your shop is now called <white>" + Text.esc(name) + "</white>.");
    }

    private void delete(Player player, String[] args) {
        boolean confirm = args.length > 0 && args[args.length - 1].equalsIgnoreCase("confirm");
        String[] nameArgs = confirm ? Arrays.copyOf(args, args.length - 1) : args;
        Shop shop = target(player, nameArgs, false);
        if (shop == null) return;
        if (!shop.owner().equals(player.getUniqueId()) && !player.hasPermission("shoppery.admin")) {
            plugin.tell(player, "<red>Only the owner can close a shop for good.");
            return;
        }
        Long asked = deleteConfirm.get(player.getUniqueId());
        if (!confirm || asked == null || System.currentTimeMillis() - asked > 30_000) {
            deleteConfirm.put(player.getUniqueId(), System.currentTimeMillis());
            plugin.tell(player, "<yellow>This removes <white>" + Text.esc(shop.name()) + "</white> as a shop (your blocks and items stay). "
                    + "Type <white>/shop delete confirm</white> within 30 seconds to go ahead.");
            return;
        }
        deleteConfirm.remove(player.getUniqueId());
        if (shop.owesAnything()) plugin.collect(shop, player);
        plugin.customers().removed(shop);
        shop.setOpen(false);
        plugin.updateSigns(shop);
        plugin.data().remove(shop);
        plugin.save(true);
        plugin.tell(player, "<yellow><white>" + Text.esc(shop.name()) + "</white> is no longer a shop.");
    }

    private boolean list(CommandSender sender) {
        if (plugin.data().all().isEmpty()) {
            plugin.tell(sender, "<gray>No shops yet.");
            return true;
        }
        plugin.tell(sender, "<white>Shops:");
        for (Shop shop : plugin.data().all()) {
            sender.sendMessage(Text.mm(" <#f4a7b9>" + Text.esc(shop.name()) + "</#f4a7b9> <gray>by " + Text.esc(shop.ownerName())
                    + " at " + shop.world() + " " + shop.centerX() + ", " + shop.centerY() + ", " + shop.centerZ()
                    + " <dark_gray>-</dark_gray> " + (shop.open() ? "<green>open" : "<red>closed")));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> out = new ArrayList<>();
            for (String s : SUBS) {
                if (s.equals("reload") && !sender.hasPermission("shoppery.admin")) continue;
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            }
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("price")) {
            if (args.length == 2) return filter(List.of("1", "2", "3", "5", "10", "auto"), args[1]);
            if (args.length == 3) {
                List<String> keys = new ArrayList<>();
                for (Resource r : Resource.values()) keys.add(r.key());
                return filter(keys, args[2]);
            }
        }
        if ((sub.equals("trust") || sub.equals("untrust")) && args.length == 2) {
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) names.add(p.getName());
            return filter(names, args[1]);
        }
        if (sub.equals("size") && args.length == 2) return filter(List.of("4", "6", "8", "10", "12"), args[1]);
        if (sub.equals("delete") && args.length == 2) return filter(List.of("confirm"), args[1]);
        return List.of();
    }

    private static List<String> filter(List<String> options, String prefix) {
        List<String> out = new ArrayList<>();
        for (String o : options) if (o.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) out.add(o);
        return out;
    }
}
