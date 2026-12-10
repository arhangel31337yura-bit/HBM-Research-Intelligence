package ri;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

final class SurveyMarker extends Item {
    SurveyMarker() {
        setRegistryName("hbmri", "survey_marker");
        setTranslationKey("hbmri.survey_marker");
        setCreativeTab(Research.EQUIPMENT);
        setMaxStackSize(1);
    }

    @Override public EnumActionResult onItemUse(EntityPlayer player, World world, BlockPos pos,
            EnumHand hand, EnumFacing facing, float hitX, float hitY, float hitZ) {
        if (world.isRemote) return EnumActionResult.SUCCESS;
        Institute institute = Institute.get(world.getMinecraftServer());
        if (!player.getUniqueID().equals(institute.director)) {
            player.sendMessage(new TextComponentTranslation("hbmri.horizon.director"));
            return EnumActionResult.FAIL;
        }
        ItemStack stack = player.getHeldItem(hand);
        NBTTagCompound selection = stack.hasTagCompound() ? stack.getTagCompound() : new NBTTagCompound();
        String key = player.isSneaking() ? "B" : "A";
        selection.setLong(key, pos.toLong());
        selection.setInteger(key + "Dimension", player.dimension);
        stack.setTagCompound(selection);
        player.sendMessage(new TextComponentTranslation("hbmri.horizon.point", key, pos.getX(), pos.getY(), pos.getZ()));
        return EnumActionResult.SUCCESS;
    }
}
