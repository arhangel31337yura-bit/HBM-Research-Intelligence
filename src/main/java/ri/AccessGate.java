package ri;

import net.minecraft.block.Block;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.init.SoundEvents;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

import java.util.Random;

final class AccessGate extends Research.Device {
    private static final PropertyBool OPEN = PropertyBool.create("open");
    private static final PropertyBool MANUAL = PropertyBool.create("manual");
    private final int clearance;

    AccessGate(String kind, int clearance) {
        super(kind);
        this.clearance = clearance;
        setDefaultState(blockState.getBaseState().withProperty(OPEN, false).withProperty(MANUAL, false));
        setHardness(6);
        setResistance(clearance == 3 ? 30 : 15);
    }

    @Override protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, OPEN, MANUAL);
    }

    @Override public int getMetaFromState(IBlockState state) {
        return (state.getValue(OPEN) ? 1 : 0) | (state.getValue(MANUAL) ? 2 : 0);
    }

    @Override public IBlockState getStateFromMeta(int meta) {
        return getDefaultState().withProperty(OPEN, (meta & 1) != 0).withProperty(MANUAL, (meta & 2) != 0);
    }

    @Override public AxisAlignedBB getCollisionBoundingBox(IBlockState state, IBlockAccess world, BlockPos pos) {
        return state.getValue(OPEN) ? NULL_AABB : FULL_BLOCK_AABB;
    }

    @Override public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player,
            EnumHand hand, EnumFacing side, float x, float y, float z) {
        if (!world.isRemote) toggle(world, pos, player, hand, side);
        return true;
    }

    void toggle(World world, BlockPos pos, EntityPlayer player, EnumHand hand, EnumFacing side) {
        ItemStack card = player.getHeldItem(hand);
        int level = card.getItem() instanceof Research.AccessCard ? ((Research.AccessCard) card.getItem()).level : 0;
        if (level > 3) level = 0;
        Institute institute = Institute.get(world.getMinecraftServer());
        Institute.Region region = institute.at(player.dimension, pos);
        int required = region == null ? clearance : Math.max(clearance, region.clearance);
        if (region != null) level = Clearance.boundLevel(institute, player, card);
        boolean admitted = level >= required && world.isBlockModifiable(player, pos) && player.canPlayerEdit(pos, side, card);
        if (region != null && admitted) {
            institute.record("GATE_GRANTED", player.getUniqueID(), region.name + " " + pos.toLong(),
                    world.getMinecraftServer().getWorld(0).getTotalWorldTime());
        }
        if (!admitted) {
            player.sendMessage(new TextComponentTranslation("hbmri.gate.denied", required));
            return;
        }
        IBlockState state = world.getBlockState(pos);
        updateGate(world, pos, state, !state.getValue(MANUAL));
    }

    private void updateGate(World world, BlockPos pos, IBlockState state, boolean manual) {
        boolean open = manual || world.isBlockPowered(pos);
        if (!open && state.getValue(OPEN) && !world.checkNoEntityCollision(new AxisAlignedBB(pos))) {
            world.setBlockState(pos, state.withProperty(MANUAL, manual), 2);
            world.scheduleUpdate(pos, this, 10);
            return;
        }
        if (world.setBlockState(pos, state.withProperty(OPEN, open).withProperty(MANUAL, manual), 3)
                && open != state.getValue(OPEN)) {
            world.playSound(null, pos, open ? SoundEvents.BLOCK_IRON_DOOR_OPEN : SoundEvents.BLOCK_IRON_DOOR_CLOSE,
                    SoundCategory.BLOCKS, 0.8F, 0.7F);
        }
    }

    @Override public void neighborChanged(IBlockState state, World world, BlockPos pos, Block block, BlockPos from) {
        if (!world.isRemote) updateGate(world, pos, state, state.getValue(MANUAL));
    }

    @Override public void onBlockAdded(World world, BlockPos pos, IBlockState state) {
        if (!world.isRemote) updateGate(world, pos, state, state.getValue(MANUAL));
    }

    @Override public void updateTick(World world, BlockPos pos, IBlockState state, Random random) {
        updateGate(world, pos, state, state.getValue(MANUAL));
    }
}
