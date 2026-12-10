package ri;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;

public final class Dialogue extends WorldSavedData {
    private static final String ID = "hbmri_dialogue";
    private NBTTagCompound histories = new NBTTagCompound();

    public Dialogue(String name) { super(name); }

    static Dialogue get(World world) {
        MapStorage storage = world.getMapStorage();
        Dialogue data = (Dialogue) storage.getOrLoadData(Dialogue.class, ID);
        if (data == null) {
            data = new Dialogue(ID);
            storage.setData(ID, data);
        }
        return data;
    }

    String history(String player) { return histories.getString(player); }

    void append(String player, String question, String answer) {
        String history = history(player) + "\n> " + question + "\n" + answer;
        int start = Math.max(0, history.length() - 8192);
        if (start > 0) start = history.indexOf('\n', start) + 1;
        histories.setString(player, history.substring(start));
        markDirty();
    }

    void clear(String player) {
        histories.removeTag(player);
        markDirty();
    }

    @Override public void readFromNBT(NBTTagCompound tag) {
        histories = tag.getCompoundTag("Histories");
    }

    @Override public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        tag.setTag("Histories", histories);
        return tag;
    }
}
