package ri;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class TerminalCommand extends CommandBase implements AutoCloseable {
    private final ApiService api;
    private final ApiAdmin apiAdmin;

    TerminalCommand(ApiService api, ApiAdmin apiAdmin) {
        this.api = api;
        this.apiAdmin = apiAdmin;
    }

    @Override public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args, BlockPos pos) {
        if (args.length == 0) return Collections.emptyList();
        if (args.length == 1) {
            return getListOfStringsMatchingLastWord(args, "calc", "history", "ask", "design", "confirm", "undo", "forget", "api");
        }
        if (!"api".equals(args[0]) || !apiAdmin.authorized(sender)) return Collections.emptyList();
        if (args.length == 2) return getListOfStringsMatchingLastWord(args, ApiAdmin.ACTIONS);
        if (args.length == 3 && "provider".equals(args[1])) return getListOfStringsMatchingLastWord(args, ApiAdmin.providers());
        if (args.length == 3 && "model".equals(args[1])) return getListOfStringsMatchingLastWord(args, apiAdmin.modelsForCompletion());
        return Collections.emptyList();
    }
    private final Map<UUID, Blueprint> proposed = new HashMap<>();
    private final Map<UUID, Blueprint> applied = new HashMap<>();
    private final Set<UUID> pending = new HashSet<>();
    private final ThreadPoolExecutor requests = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(4), task -> {
                Thread thread = new Thread(task, "hbmri-aria");
                thread.setDaemon(true);
                return thread;
            });

    @Override public String getName() { return "ri"; }
    @Override public String getUsage(ICommandSender sender) { return "hbmri.command.usage"; }
    @Override public int getRequiredPermissionLevel() { return 0; }

    @Override public void execute(MinecraftServer server, ICommandSender sender, String[] args)
            throws CommandException {
        if (args.length == 0) throw new WrongUsageException(getUsage(sender));
        if ("api".equals(args[0])) {
            apiAdmin.execute(sender, Arrays.copyOfRange(args, 1, args.length));
            return;
        }
        EntityPlayerMP player = getCommandSenderAsPlayer(sender);
        String input = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        Institute institute = Institute.get(server);
        switch (args[0]) {
            case "calc":
            case "history":
                Machine machine = (Machine) player.world.getTileEntity(target(player, "mainframe"));
                if (machine == null) throw new CommandException("hbmri.command.target", "mainframe");
                if ("history".equals(args[0])) {
                    player.sendMessage(new TextComponentString(machine.history()));
                    return;
                }
                try {
                    if (!machine.start(input)) throw new CommandException("hbmri.calc.busy");
                } catch (RuntimeException ex) {
                    throw new CommandException("hbmri.calc.invalid");
                }
                player.sendMessage(new TextComponentTranslation("hbmri.calc.started"));
                return;
            case "forget":
                if (pending.contains(player.getUniqueID())) throw new CommandException("hbmri.ai.busy");
                Dialogue.get(server.getWorld(0)).clear(player.getUniqueID().toString());
                player.sendMessage(new TextComponentTranslation("hbmri.ai.forgot"));
                return;
            case "confirm":
                if (institute.director != null) {
                    if (args.length != 2) throw new WrongUsageException("hbmri.directive.confirm_usage");
                    executeDirective(server, institute, player, parseInt(args[1], 1));
                    return;
                }
                // Compatibility path for worlds without a registered institute.
            case "undo":
                if (institute.director != null && !player.getUniqueID().equals(institute.director)) {
                    throw new CommandException("hbmri.horizon.director");
                }
                Map<UUID, Blueprint> plans = "undo".equals(args[0]) ? applied : proposed;
                UUID id = player.getUniqueID();
                Blueprint blueprint = plans.get(id);
                if (blueprint == null) throw new CommandException("hbmri.plan.missing");
                blueprint.apply(player, plans == applied);
                plans.remove(id);
                if (plans == proposed) applied.put(id, blueprint);
                player.sendMessage(new TextComponentTranslation("hbmri.plan.complete"));
                return;
            case "design":
                if (!player.isCreative()) throw new CommandException("hbmri.plan.permission");
                // Uses the same terminal and permission checks as a conversation.
            case "ask":
                if (!sender.canUseCommand(2, "ri")) throw new CommandException("hbmri.ai.permission");
                if (input.isEmpty() || input.length() > 500) throw new WrongUsageException(getUsage(sender));
                BlockPos terminal = target(player, "ai_terminal");
                Institute.Region region = institute.at(player.dimension, terminal);
                if (institute.director != null) {
                    if (!player.getUniqueID().equals(institute.director)) throw new CommandException("hbmri.horizon.director");
                    if (region == null || !region.approved.hasKey("Visited")) throw new CommandException("hbmri.directive.site");
                }
                if (!TerminalNetwork.connected(player.world, terminal, region)) throw new CommandException("hbmri.ai.core");
                ask(server, player, input, terminal, region, "design".equals(args[0]));
                return;
            default:
                throw new WrongUsageException(getUsage(sender));
        }
    }

    private void executeDirective(MinecraftServer server, Institute institute, EntityPlayerMP player, int id)
            throws CommandException {
        if (!player.getUniqueID().equals(institute.director)) throw new CommandException("hbmri.horizon.director");
        Directives book = Directives.get(server);
        NBTTagCompound item = book.document(id);
        if (!"signed".equals(item.getString("Status")) || !item.hasUniqueId("Signer")
                || !player.getUniqueID().equals(item.getUniqueId("Signer"))) {
            throw new CommandException("hbmri.directive.state", id);
        }
        Institute.Region region = institute.find(item.getString("Region"));
        BlockPos terminal = BlockPos.fromLong(item.getLong("Terminal"));
        Blueprint plan = Blueprint.parse(item.getString("Plan"), terminal, item.getInteger("Dimension"));
        if (region == null || !region.approved.hasKey("Visited") || player.dimension != region.dimension
                || !plan.fits(region) || !isBlock(player.world, terminal, "ai_terminal")
                || !TerminalNetwork.connected(player.world, terminal, region)) {
            throw new CommandException("hbmri.directive.site");
        }
        plan.apply(player, false);
        long tick = server.getWorld(0).getTotalWorldTime();
        book.markExecuted(item, tick);
        institute.record("EXECUTE", player.getUniqueID(), "G-010/" + id, tick);
        applied.put(player.getUniqueID(), plan);
        player.sendMessage(new TextComponentTranslation("hbmri.plan.complete"));
    }

    private static BlockPos target(EntityPlayerMP player, String kind) throws CommandException {
        Vec3d eyes = new Vec3d(player.posX, player.posY + player.getEyeHeight(), player.posZ);
        RayTraceResult hit = player.world.rayTraceBlocks(eyes, eyes.add(player.getLookVec().scale(5)));

        if (hit == null || hit.typeOfHit != RayTraceResult.Type.BLOCK
                || !isBlock(player.world, hit.getBlockPos(), kind)) {
            throw new CommandException("hbmri.command.target", kind);
        }
        return hit.getBlockPos();
    }

    private static boolean isBlock(World world, BlockPos pos, String kind) {
        return world.isBlockLoaded(pos) && ("hbmri:" + kind).equals(
                world.getBlockState(pos).getBlock().getRegistryName().toString());
    }

    private static String scan(World world, BlockPos center) {
        StringBuilder text = new StringBuilder("Dimension ").append(world.provider.getDimension());
        for (BlockPos pos : BlockPos.getAllInBox(center.add(-2, -1, -2), center.add(2, 1, 2))) {
            if (!world.isBlockLoaded(pos) || world.isAirBlock(pos)) continue;
            text.append('\n').append(pos.getX()).append(',').append(pos.getY()).append(',').append(pos.getZ());
            text.append(' ').append(world.getBlockState(pos).getBlock().getRegistryName());
            TileEntity tile = world.getTileEntity(pos);
            if (tile instanceof Machine) {
                String kind = world.getBlockState(pos).getBlock().getRegistryName().getPath();
                text.append(" [").append(((Machine) tile).status(kind)).append(']');
            }
        }
        return text.toString();
    }

    private void ask(MinecraftServer server, EntityPlayerMP player, String question, BlockPos terminal, Institute.Region region, boolean design)
            throws CommandException {
        UUID id = player.getUniqueID();
        if (!pending.add(id)) throw new CommandException("hbmri.ai.busy");
        Dialogue data = Dialogue.get(server.getWorld(0));
        if (design) proposed.remove(id);
        String history = design ? "" : data.history(id.toString());
        String observations = region == null ? scan(player.world, terminal) : describe(region);
        int dimension = player.dimension;
        try {
            requests.execute(() -> {
                String answer = null;
                ITextComponent reply;
                try {
                    answer = Aria.request(api, question, history, observations, design);
                    reply = new TextComponentString(Aria.name() + " | " + answer);
                } catch (ApiService.Failure ex) {
                    reply = new TextComponentTranslation(ex.getMessage(), ex.arguments);
                } catch (Exception ex) {
                    reply = new TextComponentTranslation("hbmri.ai.error");
                }
                String savedAnswer = answer;
                ITextComponent response = reply;
                server.addScheduledTask(() -> {
                    pending.remove(id);
                    EntityPlayerMP current = server.getPlayerList().getPlayerByUUID(id);
                    if (savedAnswer != null && design) {
                        if (current == null) return;
                        try {
                            Blueprint plan = Blueprint.parse(savedAnswer, terminal, dimension);
                            if (region != null) {
                                if (current.dimension != dimension || !plan.fits(region)
                                        || !isBlock(current.world, terminal, "ai_terminal")
                                        || !TerminalNetwork.connected(current.world, terminal, region)) {
                                    throw new CommandException("hbmri.directive.site");
                                }
                                int document = Directives.get(server).propose(id, question, region, terminal, savedAnswer,
                                        server.getWorld(0).getTotalWorldTime());
                                current.sendMessage(new TextComponentTranslation("hbmri.directive.created", document));
                            } else {
                                proposed.put(id, plan);
                                current.sendMessage(new TextComponentString(plan.preview()));
                                current.sendMessage(new TextComponentTranslation("hbmri.plan.preview"));
                            }
                        } catch (CommandException ex) {
                            current.sendMessage(new TextComponentTranslation(ex.getMessage(), ex.getErrorObjects()));
                        } catch (RuntimeException ex) {
                            current.sendMessage(new TextComponentTranslation("hbmri.plan.invalid"));
                        }
                        return;
                    }
                    if (savedAnswer != null) data.append(id.toString(), question, savedAnswer);
                    if (current != null) current.sendMessage(response);
                });
            });
        } catch (RejectedExecutionException ex) {
            pending.remove(id);
            throw new CommandException("hbmri.ai.busy");
        }
        player.sendMessage(new TextComponentTranslation("hbmri.ai.processing"));
    }

    private static String describe(Institute.Region region) {
        NBTTagCompound snapshot = region.approved;
        return "Approved historical survey of " + region.name + " in dimension " + region.dimension
                + " from " + region.min + " to " + region.max + ", tick " + snapshot.getLong("SurveyTick")
                + "; surveyed blocks " + snapshot.getInteger("Visited") + ", solid "
                + snapshot.getInteger("Solid") + ", identified installations and passages "
                + snapshot.getInteger("Equipment") + ". Live conditions are unknown.";
    }

    @Override public void close() {
        requests.shutdownNow();
    }
}
