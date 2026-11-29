package net.kalob.Shoppery;

import net.kyori.adventure.text.Component;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Shop signs, keeping other players out of the stock, and looking after customers. */
final class ShopListener implements Listener {

    private static final Set<String> SIGN_WORDS = Set.of("[shop]", "[shoppery]", "[open]", "[closed]");
    private static final String[] CUSTOMER_LINES = {
            "Oh! Hello there.", "Just browsing!", "I love what you've done with the place.", "Hrmm.",
            "Do you have this in green?", "Lovely day for shopping!"};

    private final ShopperyPlugin plugin;

    ShopListener(ShopperyPlugin plugin) {
        this.plugin = plugin;
    }

    // ---- signs -------------------------------------------------------------------------------

    /** Writing [Shop] on the first line of a sign inside your shop makes it an OPEN/CLOSED sign. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSign(SignChangeEvent event) {
        String first = Text.plain(event.line(0)).trim().toLowerCase(Locale.ROOT);
        if (!SIGN_WORDS.contains(first)) return;
        Player player = event.getPlayer();
        Shop shop = plugin.shopAt(event.getBlock());
        if (shop == null) {
            plugin.tell(player, "<gray>Put the sign up <white>inside</white> your shop to make it an open/closed sign.");
            return;
        }
        if (!plugin.canManage(player, shop)) {
            plugin.tell(player, "<red>Only the shopkeeper can put up a sign for <white>" + Text.esc(shop.name()) + "</white>.");
            event.setCancelled(true);
            return;
        }
        if (first.equals("[open]")) plugin.setOpen(shop, true);
        else if (first.equals("[closed]")) plugin.setOpen(shop, false);
        shop.addSign(ShopperyPlugin.pos(event.getBlock()));
        Component[] lines = lines(shop);
        for (int i = 0; i < 4; i++) event.line(i, lines[i]);
        plugin.tell(player, "<green>Sign hung! Right-click it to open or close <white>" + Text.esc(shop.name()) + "</white>.");
        org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> plugin.updateSigns(shop));
    }

    private static Component[] lines(Shop shop) {
        return new Component[]{
                Text.mm("<#c0587e><bold>✿ Shop ✿"),
                Text.mm("<black>" + Text.esc(shop.name())),
                Text.mm(shop.open() ? "<dark_green><bold>OPEN" : "<dark_red><bold>CLOSED"),
                Text.mm(shop.open() ? "<gray>Come on in!" : "<gray>See you soon!")};
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block block = event.getClickedBlock();
        if (block == null) return;
        Shop shop = plugin.shopAt(block);
        if (shop == null) return;
        Player player = event.getPlayer();

        if (block.getState(false) instanceof Sign && shop.signs().contains(ShopperyPlugin.pos(block))) {
            event.setCancelled(true);
            if (event.getHand() != EquipmentSlot.HAND) return;
            if (plugin.canManage(player, shop)) {
                boolean open = !shop.open();
                plugin.setOpen(shop, open);
                ShopperyPlugin.sound(block.getWorld(), block.getLocation().add(0.5, 0.5, 0.5),
                        open ? "block.note_block.chime" : "block.note_block.bass", 1f, open ? 1.4f : 0.8f);
                plugin.tell(player, open
                        ? "<green><white>" + Text.esc(shop.name()) + "</white> is open! Customers will start wandering in."
                        : "<yellow><white>" + Text.esc(shop.name()) + "</white> is closed. Anyone browsing will head home.");
            } else {
                plugin.tell(player, "<white>" + Text.esc(shop.name()) + "</white> <gray>is</gray> "
                        + (shop.open() ? "<green>open" : "<red>closed") + "<gray>.");
            }
            return;
        }

        boolean stock = ShopperyPlugin.isFixture(block) || plugin.isRegister(shop, block);
        if (stock && !plugin.canManage(player, shop)) {
            event.setCancelled(true);
            plugin.tell(player, "<red>That's part of <white>" + Text.esc(shop.name()) + "</white>. Only the shopkeeper can touch the stock.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        Shop shop = plugin.shopAt(block);
        if (shop == null) return;
        Shop.Pos pos = ShopperyPlugin.pos(block);
        boolean sign = shop.signs().contains(pos);
        boolean register = plugin.isRegister(shop, block);
        boolean fixture = ShopperyPlugin.isFixture(block);
        if (!sign && !register && !fixture) return;
        Player player = event.getPlayer();
        if (!plugin.canManage(player, shop)) {
            event.setCancelled(true);
            plugin.tell(player, "<red>That's part of <white>" + Text.esc(shop.name()) + "</white>.");
            return;
        }
        if (sign) shop.removeSign(pos);
        if (register) {
            shop.setRegister(null);
            plugin.tell(player, "<yellow>You took the register away. Customers can't pay until you set a new one with <white>/shop register</white>.");
        }
    }

    // ---- customers ---------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClickCustomer(PlayerInteractEntityEvent event) {
        Entity entity = event.getRightClicked();
        if (!plugin.customers().isCustomer(entity)) return;
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;
        Customer customer = plugin.customers().customer(entity);
        String name = customer == null ? "Customer" : customer.name();
        event.getPlayer().sendMessage(Text.mm("<#f7d6a0>" + name + "</#f7d6a0> <dark_gray>»</dark_gray> <white>"
                + CUSTOMER_LINES[ThreadLocalRandom.current().nextInt(CUSTOMER_LINES.length)]));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (plugin.customers().isCustomer(event.getEntity())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTransform(EntityTransformEvent event) {
        if (plugin.customers().isCustomer(event.getEntity())) event.setCancelled(true);
    }

    /** Customers are never saved, but tidy up any stragglers from a crash. */
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) {
            if (plugin.customers().isCustomer(entity) && !plugin.customers().isActive(entity)) entity.remove();
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        for (Shop shop : plugin.data().ownedBy(player.getUniqueId())) {
            shop.setOwnerName(player.getName());
            if (shop.owesAnything()) {
                plugin.tell(player, "<yellow>Your register at <white>" + Text.esc(shop.name())
                        + "</white> overflowed. Use <white>/shop collect</white> to pick up the extra payments.");
            }
        }
    }
}
