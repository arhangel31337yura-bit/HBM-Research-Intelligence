package ri;

import net.minecraft.block.Block;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

final class TerminalNetwork {
    private static final int MAX_NODES = 256;

    private TerminalNetwork() {}

    static boolean connected(World world, BlockPos terminal, Institute.Region region) {
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        queue.add(terminal);
        visited.add(terminal);
        while (!queue.isEmpty()) {
            BlockPos point = queue.removeFirst();
            for (EnumFacing side : EnumFacing.values()) {
                BlockPos next = point.offset(side);
                if (region != null && !region.contains(next) || !world.isBlockLoaded(next) || visited.contains(next)) continue;
                Block block = world.getBlockState(next).getBlock();
                if (!(block instanceof Research.Device)) continue;
                String kind = ((Research.Device) block).kind;
                if ("ai_core".equals(kind)) return true;
                if ("data_cable".equals(kind) || "patch_panel".equals(kind)) {
                    if (visited.size() >= MAX_NODES) continue;
                    visited.add(next);
                    queue.addLast(next);
                }
            }
        }
        return false;
    }
}
