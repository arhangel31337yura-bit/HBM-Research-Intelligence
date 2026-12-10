package ri;

import net.minecraftforge.fml.common.Loader;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ITickable;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.SoundCategory;
import net.minecraft.init.SoundEvents;
import net.minecraft.util.math.BlockPos;

public class Machine extends TileEntity implements ITickable {
    private String expression = "";
    private String history = "";
    private int remaining;
    private int total;
    private int output;
    private int threshold = 8;
    private boolean enabled;
    private int networkValue;
    private long networkDeadline;
    private int lastReading = -2;

    boolean start(String input) {
        if (remaining > 0) return false;
        calculate(input);
        int racks = 0;
        for (EnumFacing facing : EnumFacing.values()) {
            BlockPos neighbor = pos.offset(facing);
            if (world.isBlockLoaded(neighbor)
                    && world.getBlockState(neighbor).getBlock().getRegistryName().toString().equals("hbmri:server_rack")) {
                racks++;
            }
        }
        expression = input;
        total = remaining = Math.max(40, (60 + input.length() * 4) / (1 + racks));
        markDirty();
        return true;
    }

    private double calculate(String input) {
        if (input.isEmpty() || input.length() > 256) throw new IllegalArgumentException();
        return Loader.isModLoaded("hbm") ? HbmMachine.calculate(input) : Calculator.evaluate(input);
    }

    boolean consumeWorkPower() { return input() > 0; }
    String powerStatus() { return "redstone " + input() + "/15"; }

    String history() { return history; }
    int progress() { return total == 0 ? 0 : (total - remaining) * 100 / total; }
    int output() { return output; }

    int input() {
        return world.getRedstonePowerFromNeighbors(pos);
    }

    void adjust(String kind) {
        if ("comparator".equals(kind) || "network_controller".equals(kind)) threshold = threshold % 15 + 1;
        else enabled = !enabled;
        world.playSound(null, pos, SoundEvents.BLOCK_LEVER_CLICK, SoundCategory.BLOCKS, 0.6F, 1F);
        markDirty();
    }

    void receiveSignal(int value) {
        networkValue = value;
        networkDeadline = world.getTotalWorldTime() + 30;
    }

    int sample(String kind) {
        switch (kind) {
            case "motion_sensor": return output;
            case "geiger":
                return Loader.isModLoaded("hbm") ? normalize(HbmMachine.radiation(world, pos)) : 0;
            case "thermometer": return normalize(10 * world.getBiome(pos).getTemperature(pos));
            default: return input();
        }
    }

    private static int normalize(double value) { return (int) Math.max(0, Math.min(15, Math.round(value))); }

    String status(String kind) {
        if ("network_controller".equals(kind)) return "DATA | " + lastReading + "/15 [" + threshold + "]";
        if ("network_relay".equals(kind)) return "DATA → " + output + "/15";
        if ("mainframe".equals(kind)) {
            return "RI-01 | " + progress() + "% | " + powerStatus();
        }
        if ("comparator".equals(kind)) return input() + "/15 → " + output + "/15 [" + threshold + "]";
        if ("signal_generator".equals(kind) || "switch_panel".equals(kind)) return output + "/15";
        if ("thermometer".equals(kind)) return "Biome temperature: " + world.getBiome(pos).getTemperature(pos);
        if ("geiger".equals(kind)) {
            return Loader.isModLoaded("hbm") ? "NTM radiation: " + HbmMachine.radiation(world, pos) : "NTM —";
        }
        if ("motion_sensor".equals(kind)) return "Motion detector output: " + output + "/15";
        return input() + "/15";
    }

    @Override public void update() {
        if (world.isRemote || !(getBlockType() instanceof Research.Device)) return;
        String kind = ((Research.Device) getBlockType()).kind;
        int next = 0;
        switch (kind) {
            case "mainframe":
                if (remaining > 0 && consumeWorkPower()) {
                    if (--remaining == 0) {
                        String line = expression + " = " + calculate(expression);
                        remember(line);
                        world.playSound(null, pos, SoundEvents.BLOCK_NOTE_PLING, SoundCategory.BLOCKS, 0.6F, 0.8F);
                    }
                    markDirty();
                }
                break;
            case "network_controller":
                if (world.getTotalWorldTime() % 10 == 0) {
                    int reading = DataNetwork.poll(world, pos, threshold);
                    if (reading != lastReading) {
                        lastReading = reading;
                        remember(world.getTotalWorldTime() + " | " + reading + "/15");
                        markDirty();
                    }
                }
                break;
            case "network_relay":
                next = world.getTotalWorldTime() <= networkDeadline ? networkValue : 0;
                break;
            case "switch_panel": next = enabled ? 15 : 0; break;
            case "signal_generator": next = enabled && world.getTotalWorldTime() % 40 < 20 ? 15 : 0; break;
            case "comparator": next = input() >= threshold ? 15 : 0; break;
            case "relay": next = input() > 0 ? 15 : 0; break;
            case "motion_sensor":
                if (world.getTotalWorldTime() % 10 == 0) {
                    next = world.getClosestPlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, false) != null ? 15 : 0;
                } else next = output;
                break;
            case "siren":
                if (input() > 0 && world.getTotalWorldTime() % 40 == 0) {
                    world.playSound(null, pos, SoundEvents.BLOCK_NOTE_BASS, SoundCategory.BLOCKS, 1F, 0.5F);
                }
                break;
            default: break;
        }
        if (output != next) {
            output = next;
            markDirty();
            world.notifyNeighborsOfStateChange(pos, getBlockType(), false);
        }
    }

    private void remember(String line) {
        history = line + "\n" + history;
        if (history.length() > 4096) history = history.substring(0, 4096);
    }

    @Override public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        tag.setString("Expression", expression);
        tag.setString("History", history);
        tag.setInteger("Remaining", remaining);
        tag.setInteger("Total", total);
        tag.setInteger("Output", output);
        tag.setInteger("Threshold", threshold);
        tag.setBoolean("Enabled", enabled);
        tag.setInteger("Reading", lastReading);
        return tag;
    }

    @Override public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        expression = tag.getString("Expression");
        history = tag.getString("History");
        remaining = tag.getInteger("Remaining");
        total = tag.getInteger("Total");
        output = tag.getInteger("Output");
        if (tag.hasKey("Threshold")) threshold = tag.getInteger("Threshold");
        enabled = tag.getBoolean("Enabled");
        if (tag.hasKey("Reading")) lastReading = tag.getInteger("Reading");
        if (remaining > 0) {
            try {
                calculate(expression);
            } catch (RuntimeException ex) {
                remaining = total = 0;
            }
        }
    }
}
