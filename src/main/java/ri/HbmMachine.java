package ri;

import com.hbm.api.energymk2.IEnergyReceiverMK2;
import com.hbm.handler.radiation.ChunkRadiationManager;
import com.hbm.lib.ForgeDirection;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public final class HbmMachine extends Machine implements IEnergyReceiverMK2 {
    private static final long CAPACITY = 4000;
    private static final long COST = 20;
    private long energy;

    static Machine create() { return new HbmMachine(); }

    static double radiation(World world, BlockPos pos) {
        return ChunkRadiationManager.proxy.getRadiation(world, pos);
    }

    static double calculate(String expression) {
        double value = com.hbm.util.Calculator.evaluateExpression(expression);
        if (!Double.isFinite(value)) throw new IllegalArgumentException();
        return value;
    }

    @Override public long getPower() { return energy; }
    @Override public long getMaxPower() { return CAPACITY; }
    @Override public long getReceiverSpeed() { return 200; }

    @Override public void setPower(long power) {
        long next = Math.max(0, Math.min(CAPACITY, power));
        if (energy != next) {
            energy = next;
            markDirty();
        }
    }

    @Override public boolean isLoaded() { return world != null && !isInvalid() && world.isBlockLoaded(pos); }
    @Override public boolean canConnect(ForgeDirection direction) { return direction != ForgeDirection.UNKNOWN; }

    @Override public void update() {
        if (!world.isRemote && world.getTotalWorldTime() % 10 == 0) {
            for (EnumFacing side : EnumFacing.values()) {
                BlockPos neighbor = pos.offset(side);
                if (world.isBlockLoaded(neighbor)) {
                    trySubscribe(world, neighbor, ForgeDirection.getOrientation(side));
                }
            }
        }
        super.update();
    }

    @Override boolean consumeWorkPower() {
        if (energy < COST) return false;
        setPower(energy - COST);
        return true;
    }

    @Override String powerStatus() { return energy + "/" + CAPACITY + " HE"; }

    @Override public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        tag.setLong("Energy", energy);
        return tag;
    }

    @Override public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        energy = Math.max(0, Math.min(CAPACITY, tag.getLong("Energy")));
    }
}
