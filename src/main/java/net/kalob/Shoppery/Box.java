package net.kalob.Shoppery;

/** An axis-aligned block region in one world (inclusive corners). */
public record Box(String world, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {

    public Box {
        if (minX > maxX || minY > maxY || minZ > maxZ) throw new IllegalArgumentException("inverted box");
    }

    /** A box {@code radius} blocks each way round a centre, {@code down} below and {@code up} above it. */
    public static Box around(String world, int x, int y, int z, int radius, int down, int up) {
        return new Box(world, x - radius, y - down, z - radius, x + radius, y + up, z + radius);
    }

    public boolean contains(String world, int x, int y, int z) {
        return this.world.equals(world) && x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    /** Whether a point is inside the box or within {@code margin} blocks of it. */
    public boolean near(String world, double x, double y, double z, double margin) {
        return this.world.equals(world)
                && x >= minX - margin && x <= maxX + 1 + margin
                && y >= minY - margin && y <= maxY + 1 + margin
                && z >= minZ - margin && z <= maxZ + 1 + margin;
    }

    public boolean overlaps(Box other) {
        return world.equals(other.world)
                && minX <= other.maxX && maxX >= other.minX
                && minY <= other.maxY && maxY >= other.minY
                && minZ <= other.maxZ && maxZ >= other.minZ;
    }

    public int centerX() { return Math.floorDiv(minX + maxX, 2); }

    public int centerZ() { return Math.floorDiv(minZ + maxZ, 2); }

    public int sizeX() { return maxX - minX + 1; }

    public int sizeZ() { return maxZ - minZ + 1; }
}
