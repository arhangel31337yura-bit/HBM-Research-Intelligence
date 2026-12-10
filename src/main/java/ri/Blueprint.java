package ri;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.command.CommandException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import org.apache.logging.log4j.LogManager;

import java.util.LinkedHashMap;
import java.util.Map;

final class Blueprint {
    private static final String[] PALETTE = {"concrete_plain", "steel_plain", "ceramic_plain", "floor_plain"};
    static final String FORMAT = "Generate a blueprinted Minecraft structure within the following constraints. "
            + "Output only a JSON array, 1 to 48 objects, each formatted "
            + "{\"x\":0,\"y\":1,\"z\":1,\"block\":\"concrete_plain\"}. "
            + "Coordinates are unique offsets from the terminal, each between -6 and 6. "
            + "Allowed block names: concrete_plain, steel_plain, ceramic_plain, floor_plain. "
            + "Plan only in empty space. Never write other text.";

    private final Map<BlockPos, IBlockState> placements = new LinkedHashMap<>();
    private final int dimension;
    private final BlockPos center;

    private Blueprint(BlockPos center, int dimension) {
        this.center = center;
        this.dimension = dimension;
    }

    static Blueprint parse(String answer, BlockPos center, int dimension) {
        JsonArray blocks = new JsonParser().parse(answer).getAsJsonArray();
        if (blocks.size() == 0 || blocks.size() > 48) throw new IllegalArgumentException();
        Blueprint plan = new Blueprint(center, dimension);
        for (JsonElement element : blocks) {
            JsonObject entry = element.getAsJsonObject();
            BlockPos pos = center.add(offset(entry, "x"), offset(entry, "y"), offset(entry, "z"));
            String kind = entry.get("block").getAsString();
            Block block = null;
            for (String allowed : PALETTE) {
                if (allowed.equals(kind)) block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("hbmri", allowed));
            }
            if (block == null || plan.placements.put(pos, block.getDefaultState()) != null) {
                throw new IllegalArgumentException();
            }
        }
        return plan;
    }

    private static int offset(JsonObject entry, String key) {
        JsonElement element = entry.get(key);
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException();
        int value = element.getAsBigDecimal().intValueExact();
        if (value < -6 || value > 6) throw new IllegalArgumentException();
        return value;
    }

    String preview() {
        StringBuilder text = new StringBuilder();
        placements.forEach((pos, state) -> text.append('\n')
                .append(pos.getX()).append(' ').append(pos.getY()).append(' ').append(pos.getZ())
                .append(" → ").append(state.getBlock().getRegistryName()));
        return text.toString();
    }

    boolean fits(Institute.Region region) {
        return region.dimension == dimension && region.contains(center)
                && placements.keySet().stream().allMatch(region::contains);
    }

    String materials() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        placements.values().forEach(state -> counts.merge(state.getBlock().getRegistryName().toString(), 1, Integer::sum));
        return counts.toString();
    }

    void apply(EntityPlayerMP player, boolean undo) throws CommandException {
        if (player.dimension != dimension || player.getDistanceSqToCenter(center) > 64
                || !player.isCreative() || !player.canUseCommand(2, "ri")) {
            throw new CommandException("hbmri.plan.permission");
        }
        IBlockState air = Blocks.AIR.getDefaultState();
        for (Map.Entry<BlockPos, IBlockState> entry : placements.entrySet()) {
            BlockPos pos = entry.getKey();
            if (pos.getY() < 0 || pos.getY() >= player.world.getHeight()
                    || !player.world.isBlockLoaded(pos) || !player.world.getWorldBorder().contains(pos)
                    || !player.world.isBlockModifiable(player, pos)
                    || !player.canPlayerEdit(pos, EnumFacing.UP, player.getHeldItemMainhand())
                    || player.world.getBlockState(pos) != (undo ? entry.getValue() : air)
                    || player.world.getTileEntity(pos) != null
                    || (!undo && !player.world.checkNoEntityCollision(new net.minecraft.util.math.AxisAlignedBB(pos)))) {
                throw new CommandException("hbmri.plan.conflict", pos.toString());
            }
        }

        Map<BlockPos, IBlockState> changed = new LinkedHashMap<>();
        try {
            for (Map.Entry<BlockPos, IBlockState> entry : placements.entrySet()) {
                BlockPos pos = entry.getKey();
                BlockSnapshot snapshot = BlockSnapshot.getBlockSnapshot(player.world, pos);
                if (undo && net.minecraftforge.common.ForgeHooks.onBlockBreakEvent(player.world,
                        player.interactionManager.getGameType(), player, pos) == -1) {
                    throw new CommandException("hbmri.plan.conflict", pos.toString());
                }
                if (!player.world.setBlockState(pos, undo ? air : entry.getValue(), 2)) {
                    throw new CommandException("hbmri.plan.conflict", pos.toString());
                }
                changed.put(pos, undo ? entry.getValue() : air);
                if (!undo && ForgeEventFactory.onPlayerBlockPlace(player, snapshot, EnumFacing.UP,
                        net.minecraft.util.EnumHand.MAIN_HAND).isCanceled()) {
                    throw new CommandException("hbmri.plan.conflict", pos.toString());
                }
            }
        } catch (CommandException | RuntimeException ex) {
            changed.forEach((pos, state) -> player.world.setBlockState(pos, state, 3));
            throw ex;
        }
        changed.keySet().forEach(pos -> player.world.notifyNeighborsOfStateChange(pos,
                player.world.getBlockState(pos).getBlock(), false));
        LogManager.getLogger("hbmri").info("{} {} {} planned blocks in dimension {}:{}",
                player.getUniqueID(), undo ? "removed" : "placed", changed.size(), dimension, preview());
    }
}
