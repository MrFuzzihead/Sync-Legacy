package com.mrfuzzihead.sync.block;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBed;
import net.minecraft.item.ItemNameTag;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.ServerConfigurationManager;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;
import net.minecraft.world.WorldProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.mrfuzzihead.sync.common.Sync;
import com.mrfuzzihead.sync.common.block.BlockDualVertical;
import com.mrfuzzihead.sync.common.item.ItemSyncBlockPlacer;
import com.mrfuzzihead.sync.common.packet.PacketPlayerEnterStorage;
import com.mrfuzzihead.sync.common.shell.ShellHandler;
import com.mrfuzzihead.sync.common.tileentity.TileEntityShellConstructor;
import com.mrfuzzihead.sync.common.tileentity.TileEntityShellStorage;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.ICrashCallable;
import cpw.mods.fml.common.Loader;
import ichun.common.core.config.Config;
import ichun.common.core.network.AbstractPacket;
import ichun.common.core.network.PacketHandler;

/**
 * Interaction tests for the dual vertical block: entering a powered storage unit, the gates that stop it, creating
 * and finishing a shell constructor, renaming and marking a storage, breaking a half (drop, ownership warning and the
 * sync-fail kill). Behavior coverage that the geometry/neighbour suite in {@link BlockDualVerticalTest} does not reach.
 */
public class BlockDualVerticalInteractionTest {

    private Config previousConfig;

    private Block previousBlock;

    private Item previousPlacer;

    private boolean previousMorph;

    private Config config;

    private World world;

    private BlockDualVertical block;

    private ServerConfigurationManager configurationManager;

    private MockedStatic<FMLCommonHandler> fml;

    private MockedStatic<PacketHandler> packets;

    private List<AbstractPacket> sentToPlayer;

    @Before
    public void setUp() throws Exception {
        this.previousConfig = Sync.config;
        this.previousBlock = Sync.blockDualVertical;
        this.previousPlacer = Sync.itemBlockPlacer;
        this.previousMorph = Sync.hasMorphMod;
        Sync.hasMorphMod = false;

        this.config = mock(Config.class);
        when(this.config.getSessionInt("shellConstructionPowerRequirement")).thenReturn(48000);
        when(this.config.getInt("damageGivenOnShellConstruction")).thenReturn(2);
        Sync.config = this.config;

        this.world = mock(World.class);
        attachWorldProvider(this.world);
        this.world.rand = new Random(1234L);

        this.block = new BlockDualVertical();
        Sync.blockDualVertical = this.block;
        Sync.itemBlockPlacer = new ItemSyncBlockPlacer();

        ShellHandler.playerShells.clear();
        ShellHandler.syncInProgress.clear();
        Sync.treadmillEntityHashMap.clear();

        seedLoaderInstance();
        MinecraftServer server = mock(MinecraftServer.class);
        this.configurationManager = mock(ServerConfigurationManager.class);
        when(server.getConfigurationManager()).thenReturn(this.configurationManager);
        FMLCommonHandler fmlInstance = mock(FMLCommonHandler.class);
        when(fmlInstance.getMinecraftServerInstance()).thenReturn(server);
        this.fml = Mockito.mockStatic(FMLCommonHandler.class);
        this.fml.when(FMLCommonHandler::instance)
            .thenReturn(fmlInstance);

        this.packets = Mockito.mockStatic(PacketHandler.class);
        this.sentToPlayer = new ArrayList<>();
        this.packets.when(() -> PacketHandler.sendToPlayer(any(), any(AbstractPacket.class), any(EntityPlayer.class)))
            .thenAnswer(invocation -> {
                this.sentToPlayer.add(invocation.getArgument(1));
                return null;
            });
    }

    @After
    public void tearDown() {
        this.packets.close();
        this.fml.close();
        Sync.config = this.previousConfig;
        Sync.blockDualVertical = this.previousBlock;
        Sync.itemBlockPlacer = this.previousPlacer;
        Sync.hasMorphMod = this.previousMorph;
        ShellHandler.playerShells.clear();
        ShellHandler.syncInProgress.clear();
        Sync.treadmillEntityHashMap.clear();
    }

    // ------------------------------------------------------------------ entering a storage

    @Test
    public void collidingWithAPoweredStorageEntersIt() {
        TileEntityShellStorage storage = storage(1, 2, 3);
        storage.resyncPlayer = -10;
        when(this.world.getTileEntity(1, 2, 3)).thenReturn(storage);
        when(this.world.isBlockIndirectlyGettingPowered(1, 2, 3)).thenReturn(true);
        EntityPlayer player = nearPlayer(1, 2, 3);

        this.block.onEntityCollidedWithBlock(this.world, 1, 2, 3, player);

        assertEquals("exactly one enter packet", 1, this.sentToPlayer.size());
        assertTrue(this.sentToPlayer.get(0) instanceof PacketPlayerEnterStorage);
        assertTrue("the unit becomes occupied so the collision cannot repeat", storage.occupied);
        assertEquals("Alice", storage.getPlayerName());
        verify(player).setLocationAndAngles(1.5D, 2.0D, 3.5D, storage.getFacingYaw(), 0.0F);
        verify(this.world).markBlockForUpdate(1, 2, 3);
        verify(this.world).markBlockForUpdate(1, 3, 3);
    }

    @Test
    public void enteringAStorageIsBlockedByEachGate() {
        TileEntityShellStorage unpowered = storage(1, 2, 3);
        when(this.world.getTileEntity(1, 2, 3)).thenReturn(unpowered);
        this.block.onEntityCollidedWithBlock(this.world, 1, 2, 3, nearPlayer(1, 2, 3));
        assertFalse("an unpowered unit must not accept a player", unpowered.occupied);

        TileEntityShellStorage syncing = storage(2, 2, 3);
        syncing.syncing = true;
        when(this.world.isBlockIndirectlyGettingPowered(2, 2, 3)).thenReturn(true);
        when(this.world.getTileEntity(2, 2, 3)).thenReturn(syncing);
        this.block.onEntityCollidedWithBlock(this.world, 2, 2, 3, nearPlayer(2, 2, 3));
        assertFalse("a unit mid-sync must not be re-entered", syncing.occupied);

        TileEntityShellStorage busy = storage(3, 2, 3);
        busy.resyncPlayer = 0;
        when(this.world.isBlockIndirectlyGettingPowered(3, 2, 3)).thenReturn(true);
        when(this.world.getTileEntity(3, 2, 3)).thenReturn(busy);
        this.block.onEntityCollidedWithBlock(this.world, 3, 2, 3, nearPlayer(3, 2, 3));
        assertFalse("an unsettled resync must not be re-entered", busy.occupied);

        TileEntityShellStorage far = storage(4, 2, 3);
        when(this.world.isBlockIndirectlyGettingPowered(4, 2, 3)).thenReturn(true);
        when(this.world.getTileEntity(4, 2, 3)).thenReturn(far);
        EntityPlayer away = player("Alice", false);
        away.posX = 7.5D;
        away.posZ = 7.5D;
        setBoundingBox(away, AxisAlignedBB.getBoundingBox(7.5D, 2.0D, 7.5D, 8.5D, 3.0D, 8.5D));
        this.block.onEntityCollidedWithBlock(this.world, 4, 2, 3, away);
        assertFalse("a player outside the radius must not be seated", far.occupied);

        assertTrue("no gate may send the enter packet", this.sentToPlayer.isEmpty());
    }

    @Test
    public void collidingWithTheTopHalfEntersThroughTheBottomHalf() {
        TileEntityShellStorage bottom = storage(5, 2, 3);
        bottom.resyncPlayer = -10;
        TileEntityShellStorage top = storage(5, 3, 3);
        top.top = true;
        when(this.world.getTileEntity(5, 3, 3)).thenReturn(top);
        when(this.world.getTileEntity(5, 2, 3)).thenReturn(bottom);
        when(this.world.isBlockIndirectlyGettingPowered(5, 2, 3)).thenReturn(true);

        this.block.onEntityCollidedWithBlock(this.world, 5, 3, 3, nearPlayer(5, 2, 3));

        assertTrue(bottom.occupied);
        assertEquals(1, this.sentToPlayer.size());
    }

    // ------------------------------------------------------------------ shell constructor

    @Test
    public void samplingAConstructorNamesTheShellAndHurtsThePlayer() {
        TileEntityShellConstructor constructor = constructor(10, 64, 10);
        when(this.world.getTileEntity(10, 64, 10)).thenReturn(constructor);
        EntityPlayer player = player("Alice", false);

        assertTrue(this.block.onBlockActivated(this.world, 10, 64, 10, player, 1, 0.5F, 0.5F, 0.5F));

        assertEquals("Alice", constructor.getPlayerName());
        verify(player).attackEntityFrom(DamageSource.outOfWorld, 2);
        assertEquals("the shared damage type must be restored", "outOfWorld", DamageSource.outOfWorld.damageType);
        verify(this.world).markBlockForUpdate(10, 64, 10);
        verify(this.world).markBlockForUpdate(10, 65, 10);
    }

    @Test
    public void aCreativeOwnerCanFinishAConstructor() {
        TileEntityShellConstructor constructor = constructor(10, 64, 10);
        constructor.setPlayerName("Alice");
        when(this.world.getTileEntity(10, 64, 10)).thenReturn(constructor);
        EntityPlayer player = player("Alice", true);

        assertTrue(this.block.onBlockActivated(this.world, 10, 64, 10, player, 1, 0.5F, 0.5F, 0.5F));

        assertEquals(48000.0F, constructor.constructionProgress, 0.0F);
        verify(player, never()).attackEntityFrom(any(DamageSource.class), any(Float.class));
        verify(this.world).markBlockForUpdate(10, 64, 10);
        verify(this.world).markBlockForUpdate(10, 65, 10);
    }

    @Test
    public void aSecondPlayerCannotSampleSomeoneElsesConstructor() {
        TileEntityShellConstructor constructor = constructor(10, 64, 10);
        constructor.setPlayerName("Alice");
        when(this.world.getTileEntity(10, 64, 10)).thenReturn(constructor);

        assertFalse(this.block.onBlockActivated(this.world, 10, 64, 10, player("Bob", true), 1, 0.5F, 0.5F, 0.5F));

        assertEquals("Alice", constructor.getPlayerName());
    }

    // ------------------------------------------------------------------ storage items

    @Test
    public void aNameTagRenamesAStorage() {
        TileEntityShellStorage storage = storage(10, 64, 10);
        when(this.world.getTileEntity(10, 64, 10)).thenReturn(storage);
        EntityPlayer player = player("Alice", false);
        ItemStack tag = new ItemStack(new ItemNameTag());
        tag.setStackDisplayName("Home");
        when(player.getCurrentEquippedItem()).thenReturn(tag);

        assertTrue(this.block.onBlockActivated(this.world, 10, 64, 10, player, 1, 0.5F, 0.5F, 0.5F));

        assertEquals("Home", storage.getName());
        // The production check is post-decrement (`stackSize-- <= 0`), so a one-item tag is consumed to size zero
        // rather than cleared from the hand; vanilla drops zero-sized stacks on the next inventory update.
        assertEquals(0, tag.stackSize);
        verify(this.world).markBlockForUpdate(10, 64, 10);
        verify(this.world).markBlockForUpdate(10, 65, 10);
    }

    @Test
    public void aBedTogglesTheHomeFlag() {
        TileEntityShellStorage storage = storage(10, 64, 10);
        when(this.world.getTileEntity(10, 64, 10)).thenReturn(storage);
        EntityPlayer player = player("Alice", false);
        when(player.getCurrentEquippedItem()).thenReturn(new ItemStack(new ItemBed()));

        assertTrue(this.block.onBlockActivated(this.world, 10, 64, 10, player, 1, 0.5F, 0.5F, 0.5F));

        assertTrue(storage.isHomeUnit);
        verify(this.world).markBlockForUpdate(10, 64, 10);
        verify(this.world).markBlockForUpdate(10, 65, 10);
    }

    // ------------------------------------------------------------------ breaking a half

    @Test
    public void breakingAConstructorDropsOnePlacerAndWarnsOtherPlayers() {
        TileEntityShellConstructor bottom = constructor(10, 64, 10);
        bottom.setPlayerName("Alice");
        TileEntityShellConstructor top = constructor(10, 65, 10);
        top.top = true;
        bottom.pair = top;
        top.pair = bottom;
        when(this.world.getTileEntity(10, 64, 10)).thenReturn(bottom);
        when(this.world.getTileEntity(10, 65, 10)).thenReturn(top);

        this.block.removedByPlayer(this.world, player("Bob", false), 10, 64, 10, true);

        verify(this.world).playAuxSFX(2001, 10, 65, 10, Block.getIdFromBlock(Sync.blockDualVertical));
        verify(this.world).setBlockToAir(10, 65, 10);
        verify(this.world).setBlockToAir(10, 64, 10);
        ArgumentCaptor<EntityItem> drop = ArgumentCaptor.forClass(EntityItem.class);
        verify(this.world).spawnEntityInWorld(drop.capture());
        assertNotNull(drop.getValue());
        assertEquals(
            "a constructor drops the constructor placer",
            BlockDualVertical.META_SHELL_CONSTRUCTOR,
            drop.getValue()
                .getEntityItem()
                .getItemDamage());
        assertEquals(10, drop.getValue().delayBeforeCanPickup);
        verify(this.configurationManager).sendChatMsg(any(ChatComponentTranslation.class));
    }

    @Test
    public void creativePlayersDoNotGetAPlacerDrop() {
        TileEntityShellConstructor bottom = constructor(10, 64, 10);
        TileEntityShellConstructor top = constructor(10, 65, 10);
        top.top = true;
        bottom.pair = top;
        top.pair = bottom;
        when(this.world.getTileEntity(10, 64, 10)).thenReturn(bottom);
        when(this.world.getTileEntity(10, 65, 10)).thenReturn(top);

        this.block.removedByPlayer(this.world, player("Bob", true), 10, 64, 10, true);

        verify(this.world, never()).spawnEntityInWorld(any(Entity.class));
    }

    @Test
    public void breakingWithAStalePartnerLinkClearsThePartner() {
        TileEntityShellConstructor bottom = constructor(10, 64, 10);
        TileEntityShellConstructor top = constructor(10, 65, 10);
        top.top = true;
        // The top half keeps no back link: a stale/orphaned pair.
        top.pair = null;
        when(this.world.getTileEntity(10, 64, 10)).thenReturn(bottom);
        when(this.world.getTileEntity(10, 65, 10)).thenReturn(top);

        this.block.removedByPlayer(this.world, player("Bob", false), 10, 64, 10, true);

        verify(this.world).playAuxSFX(2001, 10, 65, 10, Block.getIdFromBlock(Sync.blockDualVertical));
        verify(this.world).setBlockToAir(10, 65, 10);
        verify(this.world, Mockito.times(1)).spawnEntityInWorld(any(EntityItem.class));
    }

    @Test
    public void breakBlockWithAStalePartnerLinkClearsThePartner() {
        TileEntityShellConstructor bottom = constructor(10, 64, 10);
        TileEntityShellConstructor top = constructor(10, 65, 10);
        top.top = true;
        top.pair = null;
        when(this.world.getTileEntity(10, 64, 10)).thenReturn(bottom);
        when(this.world.getTileEntity(10, 65, 10)).thenReturn(top);

        this.block.breakBlock(this.world, 10, 64, 10, this.block, BlockDualVertical.META_SHELL_CONSTRUCTOR);

        verify(this.world).playAuxSFX(2001, 10, 65, 10, Block.getIdFromBlock(Sync.blockDualVertical));
        verify(this.world).setBlockToAir(10, 65, 10);
    }

    @Test
    public void breakingTheTopHalfDropsOnePlacerAndClearsTheBottom() {
        TileEntityShellStorage bottom = storage(10, 64, 10);
        TileEntityShellStorage top = storage(10, 65, 10);
        top.top = true;
        bottom.pair = top;
        top.pair = bottom;
        when(this.world.getTileEntity(10, 65, 10)).thenReturn(top);
        when(this.world.getTileEntity(10, 64, 10)).thenReturn(bottom);

        this.block.removedByPlayer(this.world, player("Bob", false), 10, 65, 10, true);

        verify(this.world).playAuxSFX(2001, 10, 64, 10, Block.getIdFromBlock(Sync.blockDualVertical));
        verify(this.world).setBlockToAir(10, 64, 10);
        ArgumentCaptor<EntityItem> drop = ArgumentCaptor.forClass(EntityItem.class);
        verify(this.world, Mockito.times(1)).spawnEntityInWorld(drop.capture());
        assertEquals(
            "a top storage half drops the storage placer",
            BlockDualVertical.META_SHELL_STORAGE,
            drop.getValue()
                .getEntityItem()
                .getItemDamage());
    }

    @Test
    public void onEntityCollidedWithBlockOnAConstructorDoesNothing() {
        TileEntityShellConstructor constructor = constructor(1, 2, 3);
        when(this.world.getTileEntity(1, 2, 3)).thenReturn(constructor);
        when(this.world.getTileEntity(1, 1, 3)).thenReturn(null);

        this.block.onEntityCollidedWithBlock(this.world, 1, 2, 3, nearPlayer(1, 2, 3));

        assertTrue(this.sentToPlayer.isEmpty());
        assertEquals("", constructor.getPlayerName());
        verify(this.world, never()).markBlockForUpdate(1, 2, 3);
        verify(this.world, never()).markBlockForUpdate(1, 3, 3);
    }

    @Test
    public void breakingDuringTheSyncWindowKillsTheSyncingPlayer() {
        TileEntityShellStorage bottom = storage(10, 64, 10);
        bottom.syncing = true;
        bottom.resyncPlayer = 30;
        TileEntityShellStorage top = storage(10, 65, 10);
        top.top = true;
        bottom.pair = top;
        top.pair = bottom;
        when(this.world.getTileEntity(10, 64, 10)).thenReturn(bottom);
        when(this.world.getTileEntity(10, 65, 10)).thenReturn(top);
        EntityPlayerMP syncingPlayer = mock(EntityPlayerMP.class);
        when(this.configurationManager.func_152612_a("")).thenReturn(syncingPlayer);

        this.block.breakBlock(this.world, 10, 64, 10, this.block, BlockDualVertical.META_SHELL_STORAGE);

        verify(syncingPlayer).attackEntityFrom(DamageSource.outOfWorld, Float.MAX_VALUE);
        assertTrue("the aborted sync must be forgotten", ShellHandler.syncInProgress.isEmpty());
    }

    // ------------------------------------------------------------------ helpers

    private TileEntityShellStorage storage(int x, int y, int z) {
        return storageOn(this.world, x, y, z);
    }

    private TileEntityShellStorage storageOn(World world, int x, int y, int z) {
        TileEntityShellStorage storage = new TileEntityShellStorage();
        storage.setWorldObj(world);
        storage.top = false;
        storage.xCoord = x;
        storage.yCoord = y;
        storage.zCoord = z;
        storage.face = 2;
        return storage;
    }

    private TileEntityShellConstructor constructor(int x, int y, int z) {
        TileEntityShellConstructor constructor = new TileEntityShellConstructor();
        constructor.setWorldObj(this.world);
        constructor.top = false;
        constructor.xCoord = x;
        constructor.yCoord = y;
        constructor.zCoord = z;
        constructor.face = 2;
        return constructor;
    }

    private EntityPlayer player(String name, boolean creative) {
        EntityPlayer player = mock(EntityPlayer.class);
        player.capabilities = new PlayerCapabilities();
        player.capabilities.isCreativeMode = creative;
        when(player.getCommandSenderName()).thenReturn(name);
        return player;
    }

    private EntityPlayer nearPlayer(int x, int y, int z) {
        EntityPlayer player = player("Alice", false);
        player.posX = x + 0.5D;
        player.posZ = z + 0.5D;
        setBoundingBox(player, AxisAlignedBB.getBoundingBox(x + 0.5D, y, z + 0.5D, x + 1.5D, y + 1, z + 1.5D));
        return player;
    }

    private static void setBoundingBox(Entity entity, AxisAlignedBB box) {
        try {
            Field field = Entity.class.getDeclaredField("boundingBox");
            field.setAccessible(true);
            field.set(entity, box);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unable to set the entity bounding box", e);
        }
    }

    private static void attachWorldProvider(World world) {
        try {
            Field field = World.class.getField("provider");
            field.setAccessible(true);
            field.set(world, mock(WorldProvider.class));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unable to attach a world provider", e);
        }
    }

    /**
     * FML's static initializer builds a ModClassLoader from its own class loader, which only works inside a
     * LaunchClassLoader. Seeding Loader.instance with a mock keeps FMLCommonHandler initializable for the static mock.
     */
    private static void seedLoaderInstance() throws Exception {
        Loader loader = mock(Loader.class);
        when(loader.getCallableCrashInformation()).thenReturn(mock(ICrashCallable.class));
        Field field = Loader.class.getDeclaredField("instance");
        field.setAccessible(true);
        field.set(null, loader);
    }
}
