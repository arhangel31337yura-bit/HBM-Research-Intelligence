package ri;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

final class Clearance {
    private Clearance() {}

    static int boundLevel(Institute institute, EntityPlayer player, ItemStack stack) {
        if (player.getUniqueID().equals(institute.director)) return 5;
        if (!(stack.getItem() instanceof Research.AccessCard) || !stack.hasTagCompound()) return 0;
        NBTTagCompound card = stack.getTagCompound();
        NBTTagCompound issued = institute.credentials.getCompoundTag(player.getUniqueID().toString());
        if (!issued.hasUniqueId("Credential") || !card.hasUniqueId("Credential")
                || !issued.getUniqueId("Credential").equals(card.getUniqueId("Credential"))
                || !card.hasUniqueId("Holder") || !player.getUniqueID().equals(card.getUniqueId("Holder"))) return 0;
        long expires = issued.getLong("Expires");
        int level = issued.getInteger("Level");
        if (expires != 0 && expires <= System.currentTimeMillis()) return 0;
        return level >= 1 && level <= 4 && ((Research.AccessCard) stack.getItem()).level == level ? level : 0;
    }
}
