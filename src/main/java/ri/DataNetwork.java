package ri;

import net.minecraft.block.Block;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

final class DataNetwork {
    private static final int LIMIT = 256;

    private DataNetwork() {}

    static int poll(World world, BlockPos controller, int threshold) {
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        Set<Machine> relays = new HashSet<>();
        queue.add(controller);
        visited.add(controller);
        int strongest = 0;
        while (!queue.isEmpty()) {
            BlockPos point = queue.removeFirst();
            for (EnumFacing side : EnumFacing.values()) {
                BlockPos neighbor = point.offset(side);
                if (!world.isBlockLoaded(neighbor) || !visited.add(neighbor)) continue;
                if (visited.size() > LIMIT) return -1;

                Block block = world.getBlockState(neighbor).getBlock();
                if (!(block instanceof Research.Device)) continue;
                String kind = ((Research.Device) block).kind;
                switch (kind) {
                    case "data_cable":
                    case "patch_panel":
                        queue.addLast(neighbor);
                        break;
                    case "network_controller":
                        return -1;
                    case "voltmeter":
                    case "indicator":
                    case "oscilloscope":
                    case "motion_sensor":
                    case "geiger":
                    case "thermometer":
                    case "network_relay":
                        TileEntity tile = world.getTileEntity(neighbor);
                        if (!(tile instanceof Machine)) break;
                        Machine machine = (Machine) tile;
                        if ("network_relay".equals(kind)) relays.add(machine);
                        else strongest = Math.max(strongest, machine.sample(kind));
                        break;
                    default:
                        break;
                }
            }
        }
        int signal = strongest >= threshold ? 15 : 0;
        for (Machine relay : relays) relay.receiveSignal(signal);
        return strongest;
    }
}
