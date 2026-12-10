package ri;

import net.minecraft.block.Block;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.BlockLadder;
import net.minecraft.block.BlockRailBase;
import net.minecraft.block.BlockStairs;
import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;

final class Survey {
    private static final int BLOCKS_PER_TICK = 256;
    private static final int MAX_POINTS = 512;
    private final Institute.Region region;
    private final NBTTagList points = new NBTTagList();
    private final BlockPos.MutableBlockPos cursor;
    private int visited;
    private int solid;
    private int equipment;
    private boolean unloaded;

    Survey(Institute.Region region) {
        this.region = region;
        cursor = new BlockPos.MutableBlockPos(region.min.getX(), region.min.getY(), region.min.getZ());
    }

    boolean step(WorldServer world) {
        for (int i = 0; i < BLOCKS_PER_TICK && visited < region.volume(); i++) {
            if (!world.isBlockLoaded(cursor)) {
                unloaded = true;
                return true;
            }
            IBlockState state = world.getBlockState(cursor);
            Block block = state.getBlock();
            if (state.getMaterial().blocksMovement()) solid++;
            ResourceLocation key = block.getRegistryName();
            if (block instanceof AccessGate || block instanceof BlockDoor || block instanceof BlockLadder
                    || block instanceof BlockStairs || block instanceof BlockRailBase
                    || block instanceof Research.Device && !((Research.Device) block).full
                    || key != null && ("hbm".equals(key.getNamespace()) || "leafia".equals(key.getNamespace()))
                            && block.hasTileEntity(state)) {
                equipment++;
                if (points.tagCount() < MAX_POINTS && key != null) {
                    NBTTagCompound point = new NBTTagCompound();
                    point.setLong("Pos", cursor.toLong());
                    point.setString("Block", key.toString());
                    points.appendTag(point);
                }
            }
            visited++;
            advance();
        }
        return visited >= region.volume();
    }

    private void advance() {
        int x = cursor.getX(), y = cursor.getY(), z = cursor.getZ();
        if (x < region.max.getX()) x++;
        else {
            x = region.min.getX();
            if (z < region.max.getZ()) z++;
            else {
                z = region.min.getZ();
                y++;
            }
        }
        cursor.setPos(x, y, z);
    }

    boolean unloaded() { return unloaded; }

    NBTTagCompound finish(long tick) {
        NBTTagCompound data = new NBTTagCompound();
        data.setInteger("Visited", visited);
        data.setInteger("Solid", solid);
        data.setInteger("Equipment", equipment);
        data.setLong("SurveyTick", tick);
        data.setTag("Points", points);
        return data;
    }
}
