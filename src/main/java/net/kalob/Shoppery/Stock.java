package net.kalob.Shoppery;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.Shelf;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.List;

/** Finds the shelves, chests and barrels in a shop, and the spots a customer can stand at. */
final class Stock {

    private Stock() {}

    /** Something customers can buy from. */
    record Fixture(Block block, Inventory inventory, boolean shelf) {
        boolean hasStock() {
            for (ItemStack item : inventory.getContents()) {
                if (item != null && !item.getType().isAir() && item.getAmount() > 0) return true;
            }
            return false;
        }
    }

    /** The inventory customers shop from for this block, or null if it isn't a shop fixture. */
    static Inventory inventoryOf(BlockState state) {
        if (state instanceof Chest chest) return chest.getBlockInventory();
        if (state instanceof Barrel barrel) return barrel.getInventory();
        if (state instanceof Shelf shelf) return shelf.getInventory();
        return null;
    }

    /** Every loaded fixture in the shop, except the register. */
    static List<Fixture> fixtures(Shop shop, World world) {
        List<Fixture> list = new ArrayList<>();
        Box box = shop.box();
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                if (!world.isChunkLoaded(cx, cz)) continue;
                Chunk chunk = world.getChunkAt(cx, cz);
                for (BlockState state : chunk.getTileEntities(
                        b -> box.contains(world.getName(), b.getX(), b.getY(), b.getZ()), false)) {
                    Inventory inventory = inventoryOf(state);
                    if (inventory == null) continue;
                    Block block = state.getBlock();
                    if (shop.register() != null && shop.register().equals(ShopperyPlugin.pos(block))) continue;
                    list.add(new Fixture(block, inventory, state instanceof Shelf));
                }
            }
        }
        return list;
    }

    static List<Fixture> stocked(Shop shop, World world) {
        List<Fixture> list = new ArrayList<>();
        for (Fixture f : fixtures(shop, world)) if (f.hasStock()) list.add(f);
        return list;
    }

    // ---- standing spots ----------------------------------------------------------------------

    /** Whether a mob's feet can be in this block (air, flowers, carpet, pressure plates...). */
    static boolean feetFit(Block block) {
        if (block.isPassable() && !block.isLiquid()) return true;
        return lowCollision(block);
    }

    private static boolean lowCollision(Block block) {
        if (block.isLiquid()) return false;
        BoundingBox bb = block.getBoundingBox();
        return bb.getHeight() <= 0.2;
    }

    /** Whether a mob can stand with its feet in this block. */
    static boolean standable(Block feet) {
        if (!feetFit(feet)) return false;
        Block head = feet.getRelative(BlockFace.UP);
        if (!(head.isPassable() && !head.isLiquid())) return false;
        if (lowCollision(feet) && !feet.isPassable()) return true; // standing on carpet
        Block below = feet.getRelative(BlockFace.DOWN);
        return !below.isPassable() && !below.isLiquid();
    }

    /** Where to stand to look at a block: the nearest free spot beside it, preferring ones closer to {@code from}. */
    static Location spotBeside(Block target, Location from, Box prefer) {
        Location best = null;
        double bestScore = Double.MAX_VALUE;
        World world = target.getWorld();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx == 0 && dz == 0) continue;
                for (int dy = -2; dy <= 1; dy++) {
                    Block feet = target.getRelative(dx, dy, dz);
                    if (!standable(feet)) continue;
                    double horizontal = Math.sqrt(dx * dx + dz * dz);
                    double score = horizontal * 10 + Math.abs(dy + 0.5) * 4;
                    if (prefer != null && !prefer.contains(world.getName(), feet.getX(), feet.getY(), feet.getZ())) score += 40;
                    if (from != null) score += feet.getLocation().add(0.5, 0, 0.5).distance(from) * 0.15;
                    if (score < bestScore) {
                        bestScore = score;
                        best = standingLocation(feet);
                    }
                }
            }
        }
        if (best != null) face(best, target);
        return best;
    }

    static Location standingLocation(Block feet) {
        double y = feet.getY();
        if (!feet.isPassable()) y += feet.getBoundingBox().getHeight();
        return new Location(feet.getWorld(), feet.getX() + 0.5, y, feet.getZ() + 0.5);
    }

    /** Turns a location to face the middle of a block. */
    static void face(Location at, Block target) {
        double dx = target.getX() + 0.5 - at.getX();
        double dz = target.getZ() + 0.5 - at.getZ();
        at.setYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));
        at.setPitch(0f);
    }
}
