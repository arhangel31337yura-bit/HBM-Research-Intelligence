package ri;
import net.minecraft.block.Block; import net.minecraft.tileentity.TileEntity; import net.minecraft.util.text.TextComponentTranslation; import net.minecraftforge.fml.common.registry.GameRegistry; import net.minecraft.block.material.Material; import net.minecraft.block.state.IBlockState; import net.minecraft.creativetab.CreativeTabs; import net.minecraft.item.*; import net.minecraft.util.*; import net.minecraft.util.math.BlockPos; import net.minecraft.world.World; import net.minecraft.entity.player.EntityPlayer; import net.minecraft.util.text.TextComponentString; import net.minecraftforge.fml.common.Mod; import net.minecraftforge.fml.common.eventhandler.SubscribeEvent; import net.minecraftforge.event.RegistryEvent; import net.minecraftforge.client.event.ModelRegistryEvent; import net.minecraftforge.client.model.ModelLoader; import net.minecraft.client.renderer.block.model.ModelResourceLocation; import net.minecraftforge.fml.relauncher.Side; import net.minecraftforge.fml.common.event.*; import net.minecraftforge.fml.common.gameevent.TickEvent; import net.minecraftforge.common.MinecraftForge; import java.util.*;
@Mod(modid="hbmri", name="HBM: Research & Intelligence", version="0.3.0-api-dev.1", dependencies="after:hbm;after:leafia")
public class Research {
 static final List<Block> BLOCKS=new ArrayList<>();
 static final CreativeTabs TAB=new CreativeTabs("hbmri") { public ItemStack createIcon(){return new ItemStack(BLOCKS.get(0));} };
 static final Set<String> MACHINES = new HashSet<>(Arrays.asList(
     "mainframe", "voltmeter", "oscilloscope", "indicator", "thermometer", "switch_panel",
     "signal_generator", "comparator", "relay", "siren", "motion_sensor", "geiger", "network_controller", "network_relay"));
 static final Set<String> OUTPUTS = new HashSet<>(Arrays.asList(
     "switch_panel", "signal_generator", "comparator", "relay", "motion_sensor", "network_relay"));
 static final CreativeTabs EQUIPMENT = new CreativeTabs("hbmri_equipment") {
     @Override public ItemStack createIcon() { return new ItemStack(BLOCKS.get(30)); }
 };
 static final String[] NAMES={"concrete_plain","concrete_seam","concrete_riveted","concrete_stripe","concrete_worn","steel_plain","steel_seam","steel_riveted","steel_stripe","steel_worn","ceramic_plain","ceramic_seam","ceramic_riveted","ceramic_stripe","ceramic_worn","olive_plain","olive_seam","olive_riveted","olive_stripe","olive_worn","floor_plain","floor_seam","floor_riveted","floor_stripe","floor_worn","hazard_plain","hazard_seam","hazard_riveted","hazard_stripe","hazard_worn","voltmeter","ammeter","manometer","frequency_meter","thermometer","geiger","oscilloscope","tape_drive","relay","signal_generator","comparator","switch_panel","memory_bank","card_reader","printer","radio","server_rack","siren","emergency_light","indicator","mainframe","ai_terminal","motion_sensor","ai_core",
 "sample_analyzer","lab_scale","microscope","lab_bench","fume_hood","sample_rack","archive_shelf",
 "vent_grille","radiator","pipe_small","pipe_large","cable_tray","fluorescent_light","pressure_vessel",
 "vacuum_pump","cryogenic_capsule","antenna","chemical_cabinet","observation_monitor",
 "radiation_sign","chemical_sign","biohazard_sign",
 "data_cable","patch_panel","network_controller","network_relay",
 "airtight_gate","blast_gate","access_reader","security_lamp"};
 private java.nio.file.Path apiConfig;
 private static ApiAdmin apiAdmin;
 static ApiAdmin apiAdmin() { return apiAdmin; }

 @Mod.EventHandler public void preInit(FMLPreInitializationEvent e){
     apiConfig = e.getModConfigurationDirectory().toPath().resolve("hbmri").resolve("api");
     ApiPackets.register();
     GameRegistry.registerTileEntity(Machine.class, new ResourceLocation("hbmri", "machine"));
     if (net.minecraftforge.fml.common.Loader.isModLoaded("hbm")) {
         GameRegistry.registerTileEntity(HbmMachine.class, new ResourceLocation("hbmri", "powered_machine"));
     }}
 private TerminalCommand terminal;
 private InstituteCommand instituteCommand;
 @Mod.EventHandler public void server(FMLServerStartingEvent event) {
     ApiService api = new ApiService(apiConfig);
     apiAdmin = new ApiAdmin(event.getServer(), api);
     terminal = new TerminalCommand(api, apiAdmin);
     event.registerServerCommand(terminal);
     instituteCommand = new InstituteCommand(event.getServer());
     event.registerServerCommand(instituteCommand);
     MinecraftForge.EVENT_BUS.register(instituteCommand);
 }
 @Mod.EventHandler public void stop(FMLServerStoppingEvent event) {
     if (terminal != null) terminal.close();
     if (apiAdmin != null) {
         apiAdmin.close();
         apiAdmin = null;
     }
     if (instituteCommand != null) MinecraftForge.EVENT_BUS.unregister(instituteCommand);
 }
 @Mod.EventBusSubscriber(modid="hbmri") public static class Registry {
 @SubscribeEvent public static void blocks(RegistryEvent.Register<Block> e){for(String n:NAMES){Block b="airtight_gate".equals(n) ? new AccessGate(n, 2) : "blast_gate".equals(n) ? new AccessGate(n, 3) : new Device(n); BLOCKS.add(b); e.getRegistry().register(b);}}
 @SubscribeEvent public static void items(RegistryEvent.Register<Item> e){for(Block b:BLOCKS)e.getRegistry().register(new ItemBlock(b).setRegistryName(b.getRegistryName()));
     for (int level = 1; level <= 5; level++) e.getRegistry().register(new AccessCard(level));
     e.getRegistry().register(new SurveyMarker());
 }
 }
 @Mod.EventBusSubscriber(modid="hbmri",value=Side.CLIENT) public static class Models {
 @SubscribeEvent public static void console(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
     if (!event.getWorld().isRemote || event.getHand() != EnumHand.MAIN_HAND || event.getEntityPlayer().isSneaking()) return;
     Block block = event.getWorld().getBlockState(event.getPos()).getBlock();
     if (!(block instanceof Device)) return;
     String kind = ((Device) block).kind;
     if ("mainframe".equals(kind) || "ai_terminal".equals(kind)) {
         net.minecraft.client.Minecraft.getMinecraft().displayGuiScreen(new ConsoleScreen("mainframe".equals(kind)));
         event.setCancellationResult(EnumActionResult.SUCCESS);
         event.setCanceled(true);
     }
 }
 @SubscribeEvent public static void models(ModelRegistryEvent e) {
     for (Block block : BLOCKS) registerModel(Item.getItemFromBlock(block));
     Item marker = net.minecraftforge.fml.common.registry.ForgeRegistries.ITEMS.getValue(
             new ResourceLocation("hbmri", "survey_marker"));
     if (marker != null) registerModel(marker);
     for (int level = 1; level <= 5; level++) {
         Item card = net.minecraftforge.fml.common.registry.ForgeRegistries.ITEMS.getValue(
                 new ResourceLocation("hbmri", "access_card_" + level));
         if (card != null) registerModel(card);
     }
 }

 private static void registerModel(Item item) {
     ModelLoader.setCustomModelResourceLocation(item, 0, new ModelResourceLocation(item.getRegistryName(), "inventory"));
 }
 }
 static final class AccessCard extends Item {
     final int level;
     AccessCard(int level) {
         this.level = level;
         setRegistryName("hbmri", "access_card_" + level);
         setTranslationKey("hbmri.access_card_" + level);
         setCreativeTab(EQUIPMENT);
         setMaxStackSize(1);
     }
 }

 static class Device extends Block {
     final String kind;
     final boolean full;

     Device(String name) {
         super(Material.IRON);
         kind = name;
         full = Arrays.asList(NAMES).indexOf(name) < 30;
         setRegistryName("hbmri", name);
         setTranslationKey("hbmri." + name);
         setCreativeTab(Arrays.asList(NAMES).indexOf(name) < 30 ? TAB : EQUIPMENT);
         setHardness(2);
         setResistance(10);
         if (name.equals("emergency_light") || name.equals("fluorescent_light")) setLightLevel(.7f);
     }

     @Override public boolean isOpaqueCube(IBlockState state) { return full; }
     @Override public boolean isFullCube(IBlockState state) { return full; }

     @Override public int getLightValue(IBlockState state, net.minecraft.world.IBlockAccess world, BlockPos pos) {
         if ("security_lamp".equals(kind) && world instanceof World) {
             return ((World) world).isBlockPowered(pos) ? 14 : 0;
         }
         return super.getLightValue(state, world, pos);
     }

     @Override public void neighborChanged(IBlockState state, World world, BlockPos pos, Block block, BlockPos from) {
         if ("security_lamp".equals(kind)) world.checkLight(pos);
     }

     @Override public boolean hasTileEntity(IBlockState state) { return MACHINES.contains(kind); }
     @Override public TileEntity createTileEntity(World world, IBlockState state) { return "mainframe".equals(kind) && net.minecraftforge.fml.common.Loader.isModLoaded("hbm") ? HbmMachine.create() : new Machine(); }
     @Override public boolean canProvidePower(IBlockState state) { return OUTPUTS.contains(kind); }

     @Override public int getWeakPower(IBlockState state, net.minecraft.world.IBlockAccess world, BlockPos pos, EnumFacing side) {
         TileEntity tile = world.getTileEntity(pos);
         return OUTPUTS.contains(kind) && tile instanceof Machine ? ((Machine) tile).output() : 0;
     }

     @Override public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player,
             EnumHand hand, EnumFacing side, float x, float y, float z) {
         if ("ai_terminal".equals(kind) || "ai_core".equals(kind)) {
             if (!world.isRemote) player.sendMessage(new TextComponentTranslation("hbmri.ai.hint"));
             return true;
         }
         if ("access_reader".equals(kind)) {
             if (!world.isRemote) {
                 for (EnumFacing direction : EnumFacing.values()) {
                     BlockPos neighbor = pos.offset(direction);
                     if (!world.isBlockLoaded(neighbor)) continue;
                     Block block = world.getBlockState(neighbor).getBlock();
                     if (block instanceof AccessGate) {
                         ((AccessGate) block).toggle(world, neighbor, player, hand, side);
                         return true;
                     }
                 }
                 player.sendMessage(new TextComponentTranslation("hbmri.gate.missing"));
             }
             return true;
         }
         if ("lab_scale".equals(kind) || "sample_analyzer".equals(kind) || "microscope".equals(kind)) {
             ItemStack sample = player.getHeldItem(hand);
             if (!world.isRemote) {
                 if (sample.isEmpty()) player.sendMessage(new TextComponentTranslation("hbmri.lab.empty"));
                 else if ("lab_scale".equals(kind)) player.sendMessage(new TextComponentTranslation(
                         "hbmri.lab.count", sample.getDisplayName(), sample.getCount(), sample.getMaxStackSize()));
                 else {
                     List<String> categories = new ArrayList<>();
                     for (int id : net.minecraftforge.oredict.OreDictionary.getOreIDs(sample)) {
                         categories.add(net.minecraftforge.oredict.OreDictionary.getOreName(id));
                     }
                     player.sendMessage(new TextComponentTranslation("hbmri.lab.sample",
                             sample.getItem().getRegistryName().toString(), sample.getMetadata(),
                             categories.isEmpty() ? "—" : String.join(", ", categories)));
                 }
             }
             return true;
         }
         if (!MACHINES.contains(kind)) return false;
         if (!world.isRemote && world.getTileEntity(pos) instanceof Machine) {
             Machine machine = (Machine) world.getTileEntity(pos);
             if (player.canPlayerEdit(pos, side, player.getHeldItem(hand))
                     && world.isBlockModifiable(player, pos)
                     && ("switch_panel".equals(kind) || "signal_generator".equals(kind)
                     || (("comparator".equals(kind) || "network_controller".equals(kind)) && player.isSneaking()))) {
                 machine.adjust(kind);
             }
             player.sendMessage(new TextComponentString(machine.status(kind)));
             if ("network_controller".equals(kind) && !player.isSneaking()) {
                 String history = machine.history();
                 player.sendMessage(new TextComponentString(history.substring(0, Math.min(history.length(), 400))));
             }
             if ("mainframe".equals(kind)) player.sendMessage(new TextComponentTranslation("hbmri.calc.hint"));
         }
         return true;
     }
 }
}
