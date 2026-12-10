package ri;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class Institute extends WorldSavedData {
    static final int MAX_REGIONS = 32;
    static final int MAX_VOLUME = 262144;
    static final int MAX_SIDE = 128;
    private static final String STORAGE_NAME = "hbmri_institute";
    UUID director;
    final List<Region> regions = new ArrayList<>();
    private final NBTTagList audit = new NBTTagList();
    NBTTagCompound credentials = new NBTTagCompound();

    public Institute(String name) { super(name); }

    static Institute get(MinecraftServer server) {
        MapStorage storage = server.getWorld(0).getMapStorage();
        Institute institute = (Institute) storage.getOrLoadData(Institute.class, STORAGE_NAME);
        if (institute == null) {
            institute = new Institute(STORAGE_NAME);
            storage.setData(STORAGE_NAME, institute);
        }
        return institute;
    }

    Region find(String name) {
        for (Region region : regions) if (region.name.equals(name)) return region;
        return null;
    }

    Region at(int dimension, BlockPos pos) {
        for (Region region : regions) if (region.dimension == dimension && region.contains(pos)) return region;
        return null;
    }

    void record(String action, UUID player, String detail, long tick) {
        NBTTagCompound entry = new NBTTagCompound();
        entry.setString("Action", action);
        entry.setUniqueId("Player", player);
        entry.setString("Detail", detail);
        entry.setLong("Tick", tick);
        if (audit.tagCount() >= 128) audit.removeTag(0);
        audit.appendTag(entry);
        markDirty();
    }

    String lastEvent() {
        if (audit.tagCount() == 0) return "—";
        NBTTagCompound last = audit.getCompoundTagAt(audit.tagCount() - 1);
        return last.getLong("Tick") + " / " + last.getString("Action") + " / " + last.getString("Detail");
    }

    @Override public void readFromNBT(NBTTagCompound tag) {
        director = tag.hasUniqueId("Director") ? tag.getUniqueId("Director") : null;
        regions.clear();
        NBTTagList saved = tag.getTagList("Regions", 10);
        for (int i = 0; i < saved.tagCount(); i++) regions.add(Region.read(saved.getCompoundTagAt(i)));
        credentials = tag.getCompoundTag("Credentials");
        while (audit.tagCount() > 0) audit.removeTag(0);
        NBTTagList savedAudit = tag.getTagList("Audit", 10);
        for (int i = Math.max(0, savedAudit.tagCount() - 128); i < savedAudit.tagCount(); i++) {
            audit.appendTag(savedAudit.getCompoundTagAt(i).copy());
        }
    }

    @Override public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        if (director != null) tag.setUniqueId("Director", director);
        NBTTagList saved = new NBTTagList();
        for (Region region : regions) saved.appendTag(region.write());
        tag.setTag("Regions", saved);
        tag.setTag("Credentials", credentials.copy());
        tag.setTag("Audit", audit.copy());
        return tag;
    }

    static final class Region {
        final String name;
        final int dimension;
        final BlockPos min;
        final BlockPos max;
        final int clearance;
        NBTTagCompound pending = new NBTTagCompound();
        NBTTagCompound approved = new NBTTagCompound();

        Region(String name, int dimension, BlockPos a, BlockPos b, int clearance) {
            this.name = name;
            this.dimension = dimension;
            min = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
            max = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
            this.clearance = clearance;
        }

        boolean contains(BlockPos pos) {
            return min.getX() <= pos.getX() && pos.getX() <= max.getX()
                    && min.getY() <= pos.getY() && pos.getY() <= max.getY()
                    && min.getZ() <= pos.getZ() && pos.getZ() <= max.getZ();
        }

        boolean overlaps(Region other) {
            return dimension == other.dimension
                    && min.getX() <= other.max.getX() && other.min.getX() <= max.getX()
                    && min.getY() <= other.max.getY() && other.min.getY() <= max.getY()
                    && min.getZ() <= other.max.getZ() && other.min.getZ() <= max.getZ();
        }

        long volume() {
            return ((long) max.getX() - min.getX() + 1)
                    * ((long) max.getY() - min.getY() + 1) * ((long) max.getZ() - min.getZ() + 1);
        }

        boolean fits() {
            return (long) max.getX() - min.getX() < MAX_SIDE
                    && (long) max.getY() - min.getY() < MAX_SIDE
                    && (long) max.getZ() - min.getZ() < MAX_SIDE && volume() <= MAX_VOLUME;
        }

        NBTTagCompound write() {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setString("Name", name);
            tag.setInteger("Dimension", dimension);
            tag.setLong("Min", min.toLong());
            tag.setLong("Max", max.toLong());
            tag.setInteger("Clearance", clearance);
            tag.setTag("Pending", pending.copy());
            tag.setTag("Approved", approved.copy());
            return tag;
        }

        static Region read(NBTTagCompound tag) {
            Region region = new Region(tag.getString("Name"), tag.getInteger("Dimension"),
                    BlockPos.fromLong(tag.getLong("Min")), BlockPos.fromLong(tag.getLong("Max")),
                    tag.getInteger("Clearance"));
            region.pending = tag.getCompoundTag("Pending");
            region.approved = tag.getCompoundTag("Approved");
            return region;
        }
    }
}
