package org.bukkit.util;

import org.bukkit.Location;

/**
 * Axis-aligned box added for plugins built against Bukkit 1.13+, including MythicMobsExtension 1.738c.
 * Minecraft 1.12 has no native box type. Coordinates use the same inclusive-min, exclusive-max rule as Bukkit.
 */
public class BoundingBox implements Cloneable {
    private double minX;
    private double minY;
    private double minZ;
    private double maxX;
    private double maxY;
    private double maxZ;

    public BoundingBox() {
        this(0, 0, 0, 0, 0, 0);
    }

    public BoundingBox(double x1, double y1, double z1, double x2, double y2, double z2) {
        this.minX = Math.min(x1, x2);
        this.minY = Math.min(y1, y2);
        this.minZ = Math.min(z1, z2);
        this.maxX = Math.max(x1, x2);
        this.maxY = Math.max(y1, y2);
        this.maxZ = Math.max(z1, z2);
    }

    public static BoundingBox of(Vector corner1, Vector corner2) {
        return new BoundingBox(corner1.getX(), corner1.getY(), corner1.getZ(), corner2.getX(), corner2.getY(), corner2.getZ());
    }

    public static BoundingBox of(Location corner1, Location corner2) {
        return new BoundingBox(corner1.getX(), corner1.getY(), corner1.getZ(), corner2.getX(), corner2.getY(), corner2.getZ());
    }

    public double getMinX() {
        return minX;
    }

    public double getMinY() {
        return minY;
    }

    public double getMinZ() {
        return minZ;
    }

    public double getMaxX() {
        return maxX;
    }

    public double getMaxY() {
        return maxY;
    }

    public double getMaxZ() {
        return maxZ;
    }

    public double getWidthX() {
        return maxX - minX;
    }

    public double getHeight() {
        return maxY - minY;
    }

    public double getWidthZ() {
        return maxZ - minZ;
    }

    public double getCenterX() {
        return minX + getWidthX() * 0.5;
    }

    public double getCenterY() {
        return minY + getHeight() * 0.5;
    }

    public double getCenterZ() {
        return minZ + getWidthZ() * 0.5;
    }

    public Vector getMin() {
        return new Vector(minX, minY, minZ);
    }

    public Vector getMax() {
        return new Vector(maxX, maxY, maxZ);
    }

    public Vector getCenter() {
        return new Vector(getCenterX(), getCenterY(), getCenterZ());
    }

    public BoundingBox resize(double x1, double y1, double z1, double x2, double y2, double z2) {
        this.minX = Math.min(x1, x2);
        this.minY = Math.min(y1, y2);
        this.minZ = Math.min(z1, z2);
        this.maxX = Math.max(x1, x2);
        this.maxY = Math.max(y1, y2);
        this.maxZ = Math.max(z1, z2);
        return this;
    }

    public BoundingBox shift(double shiftX, double shiftY, double shiftZ) {
        minX += shiftX;
        minY += shiftY;
        minZ += shiftZ;
        maxX += shiftX;
        maxY += shiftY;
        maxZ += shiftZ;
        return this;
    }

    public BoundingBox shift(Vector shift) {
        return shift(shift.getX(), shift.getY(), shift.getZ());
    }

    public BoundingBox expand(double negativeX, double negativeY, double negativeZ, double positiveX, double positiveY, double positiveZ) {
        minX -= negativeX;
        minY -= negativeY;
        minZ -= negativeZ;
        maxX += positiveX;
        maxY += positiveY;
        maxZ += positiveZ;
        return this;
    }

    public BoundingBox expand(double x, double y, double z) {
        return expand(x, y, z, x, y, z);
    }

    public BoundingBox expand(Vector expansion) {
        return expand(expansion.getX(), expansion.getY(), expansion.getZ());
    }

    public BoundingBox expand(double expansion) {
        return expand(expansion, expansion, expansion);
    }

    public BoundingBox expandDirectional(Vector direction) {
        return expandDirectional(direction.getX(), direction.getY(), direction.getZ());
    }

    public BoundingBox expandDirectional(double dirX, double dirY, double dirZ) {
        if (dirX >= 0) maxX += dirX;
        else minX += dirX;
        if (dirY >= 0) maxY += dirY;
        else minY += dirY;
        if (dirZ >= 0) maxZ += dirZ;
        else minZ += dirZ;
        return this;
    }

    public BoundingBox union(double posX, double posY, double posZ) {
        minX = Math.min(minX, posX);
        minY = Math.min(minY, posY);
        minZ = Math.min(minZ, posZ);
        maxX = Math.max(maxX, posX);
        maxY = Math.max(maxY, posY);
        maxZ = Math.max(maxZ, posZ);
        return this;
    }

    public BoundingBox union(Vector position) {
        return union(position.getX(), position.getY(), position.getZ());
    }

    public BoundingBox union(Location position) {
        return union(position.getX(), position.getY(), position.getZ());
    }

    public BoundingBox union(BoundingBox other) {
        minX = Math.min(minX, other.minX);
        minY = Math.min(minY, other.minY);
        minZ = Math.min(minZ, other.minZ);
        maxX = Math.max(maxX, other.maxX);
        maxY = Math.max(maxY, other.maxY);
        maxZ = Math.max(maxZ, other.maxZ);
        return this;
    }

    public BoundingBox intersection(BoundingBox other) {
        minX = Math.max(minX, other.minX);
        minY = Math.max(minY, other.minY);
        minZ = Math.max(minZ, other.minZ);
        maxX = Math.min(maxX, other.maxX);
        maxY = Math.min(maxY, other.maxY);
        maxZ = Math.min(maxZ, other.maxZ);
        return this;
    }

    public boolean contains(double x, double y, double z) {
        return x >= minX && x < maxX && y >= minY && y < maxY && z >= minZ && z < maxZ;
    }

    public boolean contains(Vector position) {
        return contains(position.getX(), position.getY(), position.getZ());
    }

    public boolean contains(BoundingBox other) {
        return other.minX >= minX && other.maxX <= maxX
                && other.minY >= minY && other.maxY <= maxY
                && other.minZ >= minZ && other.maxZ <= maxZ;
    }

    public boolean overlaps(BoundingBox other) {
        return maxX > other.minX && minX < other.maxX
                && maxY > other.minY && minY < other.maxY
                && maxZ > other.minZ && minZ < other.maxZ;
    }

    @Override
    public BoundingBox clone() {
        try {
            return (BoundingBox) super.clone();
        } catch (CloneNotSupportedException e) {
            throw new AssertionError(e);
        }
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (!(obj instanceof BoundingBox)) return false;
        BoundingBox other = (BoundingBox) obj;
        return Double.doubleToLongBits(minX) == Double.doubleToLongBits(other.minX)
                && Double.doubleToLongBits(minY) == Double.doubleToLongBits(other.minY)
                && Double.doubleToLongBits(minZ) == Double.doubleToLongBits(other.minZ)
                && Double.doubleToLongBits(maxX) == Double.doubleToLongBits(other.maxX)
                && Double.doubleToLongBits(maxY) == Double.doubleToLongBits(other.maxY)
                && Double.doubleToLongBits(maxZ) == Double.doubleToLongBits(other.maxZ);
    }

    @Override
    public int hashCode() {
        int result = 1;
        result = 31 * result + Double.hashCode(minX);
        result = 31 * result + Double.hashCode(minY);
        result = 31 * result + Double.hashCode(minZ);
        result = 31 * result + Double.hashCode(maxX);
        result = 31 * result + Double.hashCode(maxY);
        result = 31 * result + Double.hashCode(maxZ);
        return result;
    }

    @Override
    public String toString() {
        return "BoundingBox[" + minX + "," + minY + "," + minZ + " -> " + maxX + "," + maxY + "," + maxZ + "]";
    }
}
