package ri;

import net.minecraft.command.CommandException;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;

import java.util.UUID;

public final class Directives extends WorldSavedData {
    private static final String STORAGE_NAME = "hbmri_directives";
    private static final int MAX_DOCUMENTS = 256;
    private static final String PREFIX = "hbmri.directive.";
    private NBTTagCompound entries = new NBTTagCompound();
    private int sequence;

    public Directives(String name) { super(name); }

    static Directives get(MinecraftServer server) {
        MapStorage storage = server.getWorld(0).getMapStorage();
        Directives data = (Directives) storage.getOrLoadData(Directives.class, STORAGE_NAME);
        if (data == null) {
            data = new Directives(STORAGE_NAME);
            storage.setData(STORAGE_NAME, data);
        }
        return data;
    }

    int propose(UUID initiator, String objective, Institute.Region region, BlockPos terminal, String json, long tick)
            throws CommandException {
        if (sequence >= MAX_DOCUMENTS) throw new CommandException(PREFIX + "full");
        NBTTagCompound document = new NBTTagCompound();
        document.setUniqueId("Initiator", initiator);
        document.setString("Title", "A.R.I.A. / G-010");
        document.setString("Objective", objective);
        document.setInteger("Clearance", region.clearance);
        document.setString("Region", region.name);
        document.setInteger("Dimension", region.dimension);
        document.setLong("Terminal", terminal.toLong());
        document.setString("Plan", json);
        document.setLong("Created", tick);
        document.setString("Status", "pending");
        entries.setTag(Integer.toString(++sequence), document);
        markDirty();
        return sequence;
    }

    NBTTagCompound document(int id) throws CommandException {
        if (!entries.hasKey(Integer.toString(id), 10)) throw new CommandException(PREFIX + "unknown", id);
        return entries.getCompoundTag(Integer.toString(id));
    }

    int latest() { return sequence; }

    void decide(int id, UUID director, String reason, boolean approve, long tick) throws CommandException {
        NBTTagCompound document = document(id);
        if (!"pending".equals(document.getString("Status"))) throw new CommandException(PREFIX + "state", id);
        document.setUniqueId("Signer", director);
        document.setString("Status", approve ? "signed" : "rejected");
        document.setString("Reason", reason);
        document.setLong("Decision", tick);
        markDirty();
    }

    void markExecuted(NBTTagCompound document, long tick) {
        document.setString("Status", "executed");
        document.setLong("Executed", tick);
        markDirty();
    }

    @Override public void readFromNBT(NBTTagCompound tag) {
        entries = tag.getCompoundTag("Documents");
        sequence = tag.getInteger("Sequence");
    }

    @Override public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        tag.setTag("Documents", entries.copy());
        tag.setInteger("Sequence", sequence);
        return tag;
    }
}
