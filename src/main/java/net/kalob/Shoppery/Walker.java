package net.kalob.Shoppery;

import com.destroystokyo.paper.entity.Pathfinder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Openable;
import org.bukkit.entity.Villager;

import java.util.ArrayList;
import java.util.List;

/**
 * Walks a customer from where they are to a spot. The route comes from Minecraft's
 * own pathfinding (so they go round counters and through doors), and the customer
 * glides along it at a gentle stroll. They're kept "unaware" so villager brains
 * can't wander them off to bed. If there's no route, or they get stuck, they slip
 * through in a little puff of cloud instead.
 */
final class Walker {

    /** How many legs were walked along a path vs. poofed (for the self-test report). */
    static int walkedLegs, poofedLegs;
    /** Why the last route couldn't be found (for the self-test report). */
    static String lastRouteProblem = "none";

    private final ShopperyPlugin plugin;
    private final Villager villager;
    private final Location target;
    private final List<Location> points = new ArrayList<>();
    private final double speed;
    private Location at;
    private int index;
    private int ticksLeft;
    private int delay;
    private boolean done;
    private final boolean walked;

    Walker(ShopperyPlugin plugin, Villager villager, Location target, double speed) {
        this.plugin = plugin;
        this.villager = villager;
        this.target = target.clone();
        this.speed = speed;
        this.at = villager.getLocation();

        List<Location> route = route(villager, target);
        if (route == null) {
            walked = false;
            delay = 12;
            ticksLeft = 1;
        } else {
            walked = true;
            points.addAll(route);
            double length = 0;
            Location prev = at;
            for (Location p : points) {
                length += p.distance(prev);
                prev = p;
            }
            ticksLeft = (int) (length / speed * 1.6) + 60;
        }
    }

    /** Whether this leg follows a real path (false: they'll poof there). */
    boolean walked() { return walked; }

    private static List<Location> route(Villager villager, Location target) {
        if (villager.getWorld() != target.getWorld()) return null;
        if (villager.getLocation().distanceSquared(target) < 0.3 * 0.3) return new ArrayList<>(List.of(target.clone()));
        try {
            Pathfinder pathfinder = villager.getPathfinder();
            pathfinder.setCanOpenDoors(true);
            pathfinder.setCanPassDoors(true);
            Pathfinder.PathResult path = pathfinder.findPath(target, 0);
            if (path == null || !path.canReachFinalPoint()) path = pathfinder.findPath(target, 1);
            if (path == null) {
                lastRouteProblem = "no path (onGround=" + villager.isOnGround() + ")";
                return null;
            }
            if (!path.canReachFinalPoint()) {
                lastRouteProblem = "path can't reach the spot";
                return null;
            }
            List<Location> list = new ArrayList<>();
            for (Location p : path.getPoints()) list.add(new Location(p.getWorld(), p.getBlockX() + 0.5, p.getY(), p.getBlockZ() + 0.5));
            if (list.isEmpty()) return null;
            Location last = list.getLast();
            if (last.distanceSquared(target) > 2.5 * 2.5) {
                lastRouteProblem = "path ends too far away";
                return null;
            }
            list.add(target.clone());
            return list;
        } catch (RuntimeException e) {
            lastRouteProblem = e.toString();
            return null;
        }
    }

    /** Moves one tick. Returns true once they've arrived. */
    boolean tick() {
        if (done) return true;
        if (!villager.isValid()) {
            done = true;
            return true;
        }
        if (delay > 0) {
            delay--;
            return false;
        }
        if (--ticksLeft < 0 || points.isEmpty()) {
            poof();
            return true;
        }
        double budget = speed;
        Location next = points.get(index);
        while (budget > 0) {
            double dist = at.distance(next);
            if (dist <= budget) {
                at = next.clone();
                budget -= dist;
                index++;
                if (index >= points.size()) {
                    arrive();
                    return true;
                }
                next = points.get(index);
            } else {
                double f = budget / dist;
                at = at.clone().add(next.clone().subtract(at).toVector().multiply(f));
                budget = 0;
            }
        }
        openDoorsNear(next);
        double dx = next.getX() - at.getX(), dz = next.getZ() - at.getZ();
        float yaw = (dx * dx + dz * dz) > 1e-4 ? (float) Math.toDegrees(Math.atan2(-dx, dz)) : at.getYaw();
        at.setYaw(yaw);
        at.setPitch(0f);
        villager.teleport(at);
        villager.setRotation(yaw, 0f);
        return false;
    }

    private void arrive() {
        walkedLegs++;
        Location end = target.clone();
        villager.teleport(end);
        villager.setRotation(end.getYaw(), end.getPitch());
        done = true;
    }

    /** No route: a puff of cloud here, and there. */
    void poof() {
        poofedLegs++;
        Location from = villager.getLocation();
        from.getWorld().spawnParticle(Particle.CLOUD, from.clone().add(0, 1, 0), 10, 0.25, 0.4, 0.25, 0.01);
        Location end = target.clone();
        villager.teleport(end);
        villager.setRotation(end.getYaw(), end.getPitch());
        end.getWorld().spawnParticle(Particle.CLOUD, end.clone().add(0, 1, 0), 10, 0.25, 0.4, 0.25, 0.01);
        done = true;
    }

    /** Opens a closed wooden door or gate in their way, and shuts it behind them. */
    private void openDoorsNear(Location next) {
        if (at.distanceSquared(next) > 1.6 * 1.6) return;
        for (int dy = 0; dy <= 1; dy++) {
            Block block = next.getBlock().getRelative(0, dy, 0);
            if (!(Tag.WOODEN_DOORS.isTagged(block.getType()) || Tag.FENCE_GATES.isTagged(block.getType()))) continue;
            BlockData data = block.getBlockData();
            if (!(data instanceof Openable openable) || openable.isOpen()) continue;
            openable.setOpen(true);
            block.setBlockData(openable);
            ShopperyPlugin.sound(block.getWorld(), block.getLocation().add(0.5, 0.5, 0.5),
                    Tag.FENCE_GATES.isTagged(block.getType()) ? "block.fence_gate.open" : "block.wooden_door.open", 0.8f, 1f);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                BlockData now = block.getBlockData();
                if (now instanceof Openable o && o.isOpen()) {
                    o.setOpen(false);
                    block.setBlockData(o);
                    ShopperyPlugin.sound(block.getWorld(), block.getLocation().add(0.5, 0.5, 0.5),
                            Tag.FENCE_GATES.isTagged(block.getType()) ? "block.fence_gate.close" : "block.wooden_door.close", 0.8f, 1f);
                }
            }, 40L);
            break;
        }
    }
}
