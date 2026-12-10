package ri;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.registry.ForgeRegistries;

import java.util.Arrays;
import java.util.UUID;

final class InstituteCommand extends CommandBase {
    private static final long MAX_MINUTES = 43200;
    private static final String PREFIX = "hbmri.horizon.";
    private final MinecraftServer server;
    private Survey survey;
    private Institute.Region surveying;

    InstituteCommand(MinecraftServer server) { this.server = server; }

    @Override public String getName() { return "horizon"; }
    @Override public int getRequiredPermissionLevel() { return 0; }
    @Override public boolean checkPermission(MinecraftServer server, ICommandSender sender) {
        return sender instanceof EntityPlayerMP;
    }
    @Override public String getUsage(ICommandSender sender) { return PREFIX + "usage"; }

    @Override public void execute(MinecraftServer server, ICommandSender sender, String[] args)
            throws CommandException {
        EntityPlayerMP player = getCommandSenderAsPlayer(sender);
        Institute institute = Institute.get(server);
        if (args.length == 0) throw new WrongUsageException(getUsage(sender));
        if ("found".equals(args[0]) && args.length == 1) {
            if (!sender.canUseCommand(4, getName()) || institute.director != null) {
                throw new CommandException(PREFIX + "found_denied");
            }
            institute.director = player.getUniqueID();
            institute.record("FOUND", institute.director, "G-01", tick());
            give(player, new ItemStack(item("survey_marker")));
            message(player, "founded");
            return;
        }
        if ("status".equals(args[0]) && args.length == 1) {
            if (institute.director == null) message(player, "unfounded");
            else message(player, "status", institute.regions.size());
            return;
        }
        if (!player.getUniqueID().equals(institute.director)) throw new CommandException(PREFIX + "director");
        switch (args[0]) {
            case "marker":
                requireArgs(args, 1, sender);
                give(player, new ItemStack(item("survey_marker")));
                break;
            case "register":
                requireArgs(args, 3, sender);
                register(institute, player, args[1], parseInt(args[2], 1, 5));
                break;
            case "list":
                requireArgs(args, 1, sender);
                for (Institute.Region region : institute.regions) {
                    message(player, "region", region.name, region.dimension, region.clearance,
                            coordinates(region.min), coordinates(region.max));
                }
                if (institute.regions.isEmpty()) message(player, "empty");
                break;
            case "survey":
                requireArgs(args, 2, sender);
                start(institute, region(institute, args[1]), player);
                break;
            case "map":
                requireArgs(args, 2, sender);
                showMap(player, region(institute, args[1]));
                break;
            case "approve":
                requireArgs(args, 2, sender);
                Institute.Region region = region(institute, args[1]);
                if (!region.pending.hasKey("Visited")) throw new CommandException(PREFIX + "no_pending");
                region.approved = region.pending;
                region.pending = new NBTTagCompound();
                institute.record("APPROVE", player.getUniqueID(), region.name, tick());
                message(player, "approved", region.name);
                break;
            case "issue":
                requireArgs(args, 4, sender);
                issue(institute, getPlayer(server, sender, args[1]), parseInt(args[2], 1, 4),
                        parseInt(args[3], 0, (int) MAX_MINUTES));
                message(player, "issued", args[1], args[2]);
                break;
            case "revoke":
                requireArgs(args, 2, sender);
                EntityPlayerMP target = getPlayer(server, sender, args[1]);
                institute.credentials.removeTag(target.getUniqueID().toString());
                institute.record("REVOKE", player.getUniqueID(), target.getName(), tick());
                message(player, "revoked", target.getName());
                break;
            case "documents":
                requireArgs(args, 1, sender);
                Directives book = Directives.get(server);
                if (book.latest() == 0) message(player, "no_documents");
                for (int id = Math.max(1, book.latest() - 9); id <= book.latest(); id++) {
                    NBTTagCompound item = book.document(id);
                    player.sendMessage(new TextComponentTranslation("hbmri.directive.list", id, item.getString("Title"),
                            new TextComponentTranslation("hbmri.directive." + item.getString("Status"))));
                }
                break;
            case "document":
                requireArgs(args, 2, sender);
                showDocument(player, parseInt(args[1], 1));
                break;
            case "sign":
            case "reject":
                boolean approve = "sign".equals(args[0]);
                if (args.length < 2 || approve && args.length != 2) throw new WrongUsageException(getUsage(sender));
                int number = parseInt(args[1], 1);
                String reason = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                if (reason.length() > 200) throw new WrongUsageException(getUsage(sender));
                Directives.get(server).decide(number, player.getUniqueID(), reason, approve, tick());
                institute.record(approve ? "SIGN" : "REJECT", player.getUniqueID(), "G-010/" + number, tick());
                player.sendMessage(new TextComponentTranslation(approve ? "hbmri.directive.sign_ok" : "hbmri.directive.reject_ok", number));
                break;
            case "audit":
                requireArgs(args, 1, sender);
                message(player, "audit", institute.lastEvent());
                break;
            default:
                throw new WrongUsageException(getUsage(sender));
        }
    }

    private void requireArgs(String[] args, int count, ICommandSender sender) throws WrongUsageException {
        if (args.length != count) throw new WrongUsageException(getUsage(sender));
    }

    private static Institute.Region region(Institute institute, String name) throws CommandException {
        Institute.Region region = institute.find(name);
        if (region == null) throw new CommandException(PREFIX + "unknown", name);
        return region;
    }

    private void register(Institute institute, EntityPlayerMP player, String name, int clearance)
            throws CommandException {
        ItemStack stack = player.getHeldItemMainhand();
        NBTTagCompound tag = stack.getTagCompound();
        if (!(stack.getItem() instanceof SurveyMarker) || tag == null || !tag.hasKey("A", 4)
                || !tag.hasKey("B", 4) || tag.getInteger("ADimension") != player.dimension
                || tag.getInteger("BDimension") != player.dimension) {
            throw new CommandException(PREFIX + "selection");
        }
        if (!name.matches("[A-Za-z0-9_-]{1,24}") || institute.find(name) != null) {
            throw new CommandException(PREFIX + "name");
        }
        Institute.Region region = new Institute.Region(name, player.dimension, BlockPos.fromLong(tag.getLong("A")),
                BlockPos.fromLong(tag.getLong("B")), clearance);
        if (!region.fits() || institute.regions.size() >= Institute.MAX_REGIONS
                || region.min.getY() < 0 || region.max.getY() >= player.world.getHeight()
                || !player.world.getWorldBorder().contains(region.min)
                || !player.world.getWorldBorder().contains(region.max)) throw new CommandException(PREFIX + "bounds");
        for (Institute.Region previous : institute.regions) {
            if (region.overlaps(previous)) throw new CommandException(PREFIX + "overlap", previous.name);
        }
        institute.regions.add(region);
        institute.record("REGISTER", player.getUniqueID(), name, tick());
        message(player, "registered", name, region.volume());
    }

    private void start(Institute institute, Institute.Region region, EntityPlayerMP player) throws CommandException {
        if (survey != null) throw new CommandException(PREFIX + "busy");
        if (player.dimension != region.dimension) throw new CommandException(PREFIX + "dimension");
        WorldServer world = server.getWorld(region.dimension);
        if (world == null) throw new CommandException(PREFIX + "dimension");
        for (int x = region.min.getX() >> 4; x <= region.max.getX() >> 4; x++) {
            for (int z = region.min.getZ() >> 4; z <= region.max.getZ() >> 4; z++) {
                if (!world.isBlockLoaded(new BlockPos(x << 4, region.min.getY(), z << 4))) {
                    throw new CommandException(PREFIX + "unloaded");
                }
            }
        }
        survey = new Survey(region);
        surveying = region;
        institute.record("SURVEY_START", player.getUniqueID(), region.name, tick());
        message(player, "scanning", region.name);
    }

    @SubscribeEvent public void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || survey == null) return;
        WorldServer world = server.getWorld(surveying.dimension);
        if (world != null && !survey.step(world)) return;
        Institute institute = Institute.get(server);
        boolean success = world != null && !survey.unloaded();
        if (success) surveying.pending = survey.finish(tick());
        institute.record(success ? "SURVEY_DONE" : "SURVEY_INTERRUPTED", institute.director, surveying.name, tick());
        EntityPlayerMP player = server.getPlayerList().getPlayerByUUID(institute.director);
        if (player != null) message(player, success ? "surveyed" : "unloaded", surveying.name);
        survey = null;
        surveying = null;
    }

    private static void showMap(EntityPlayerMP player, Institute.Region region) throws CommandException {
        boolean pending = region.pending.hasKey("Visited");
        NBTTagCompound snapshot = pending ? region.pending : region.approved;
        if (!snapshot.hasKey("Visited")) throw new CommandException(PREFIX + "no_map");
        message(player, pending ? "draft" : "snapshot", region.name, snapshot.getLong("SurveyTick"),
                snapshot.getInteger("Visited"), snapshot.getInteger("Solid"), snapshot.getInteger("Equipment"));
        NBTTagList points = snapshot.getTagList("Points", 10);
        for (int i = 0; i < Math.min(points.tagCount(), 8); i++) {
            NBTTagCompound point = points.getCompoundTagAt(i);
            player.sendMessage(new TextComponentString(coordinates(BlockPos.fromLong(point.getLong("Pos")))
                    + "  " + point.getString("Block")));
        }
    }

    private void showDocument(EntityPlayerMP player, int id) throws CommandException {
        NBTTagCompound document = Directives.get(server).document(id);
        Blueprint plan = Blueprint.parse(document.getString("Plan"), BlockPos.fromLong(document.getLong("Terminal")),
                document.getInteger("Dimension"));
        player.sendMessage(new TextComponentTranslation("hbmri.directive.header", id, document.getString("Title"),
                document.getString("Region"), document.getInteger("Clearance"), document.getLong("Created")));
        player.sendMessage(new TextComponentTranslation("hbmri.directive.objective", document.getString("Objective"),
                document.getUniqueId("Initiator"), plan.materials()));
        player.sendMessage(new TextComponentTranslation("hbmri.directive.status",
                new TextComponentTranslation("hbmri.directive." + document.getString("Status")),
                document.hasUniqueId("Signer") ? document.getUniqueId("Signer") : "—", document.getString("Reason")));
        player.sendMessage(new TextComponentTranslation("hbmri.directive.conditions"));
        player.sendMessage(new TextComponentString(plan.preview()));
    }

    private void issue(Institute institute, EntityPlayerMP holder, int level, int minutes) {
        UUID id = UUID.randomUUID();
        NBTTagCompound tag = new NBTTagCompound();
        tag.setUniqueId("Credential", id);
        tag.setUniqueId("Holder", holder.getUniqueID());
        tag.setInteger("Level", level);
        tag.setLong("Expires", minutes == 0 ? 0 : System.currentTimeMillis() + 60000L * minutes);
        ItemStack card = new ItemStack(item("access_card_" + level));
        card.setTagCompound(tag.copy());
        institute.credentials.setTag(holder.getUniqueID().toString(), tag);
        institute.record("ISSUE", institute.director, holder.getName() + "/" + level, tick());
        give(holder, card);
    }

    private static Item item(String key) {
        return ForgeRegistries.ITEMS.getValue(new ResourceLocation("hbmri", key));
    }

    private static void give(EntityPlayerMP player, ItemStack stack) {
        if (!player.inventory.addItemStackToInventory(stack)) player.dropItem(stack, false);
    }

    private static String coordinates(BlockPos pos) { return pos.getX() + "," + pos.getY() + "," + pos.getZ(); }
    private long tick() { return server.getWorld(0).getTotalWorldTime(); }

    private static void message(EntityPlayerMP player, String key, Object... args) {
        player.sendMessage(new TextComponentTranslation(PREFIX + key, args));
    }
}
