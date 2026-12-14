package com.mrfuzzihead.sync.tileentity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.InventoryEnderChest;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.ItemInWorldManager;
import net.minecraft.server.management.ServerConfigurationManager;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.Teleporter;
import net.minecraft.world.World;
import net.minecraft.world.WorldProvider;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraftforge.common.util.ForgeDirection;

import org.apache.logging.log4j.Logger;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.mrfuzzihead.sync.common.Sync;
import com.mrfuzzihead.sync.common.packet.PacketNBT;
import com.mrfuzzihead.sync.common.packet.PacketZoomCamera;
import com.mrfuzzihead.sync.common.shell.ShellHandler;
import com.mrfuzzihead.sync.common.shell.TeleporterShell;
import com.mrfuzzihead.sync.common.tileentity.TileEntityDualVertical;
import com.mrfuzzihead.sync.common.tileentity.TileEntityShellStorage;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.ICrashCallable;
import cpw.mods.fml.common.Loader;
import ichun.common.core.config.Config;
import ichun.common.core.network.AbstractPacket;
import ichun.common.core.network.PacketHandler;

/**
 * Drives the {@code resyncPlayer} countdown in {@link TileEntityDualVertical#updateEntity()} one tick per call. Each
 * test seeds the counter so that exactly one boundary fires, then asserts that boundary's observable effect and that
 * the neighbouring boundaries stayed inert. FML's server lookup, the packet sender and the shell registry are static
 * mocks so nothing touches a real server, network or chunk manager.
 */
public class TileEntityDualVerticalResyncTest {

    private static final String PLAYER_NAME = "Alice";
    private static final int SHELL_X = 2;
    private static final int SHELL_Y = 64;
    private static final int SHELL_Z = 3;

    /** Minimal concrete subclass; keeps the shell-storage and constructor overrides out of the base countdown. */
    private static class TestDualVertical extends TileEntityDualVertical {

        @Override
        public int receiveEnergy(ForgeDirection from, int maxReceive, boolean simulate) {
            return 0;
        }

        @Override
        public int extractEnergy(ForgeDirection from, int maxExtract, boolean simulate) {
            return 0;
        }

        @Override
        public int getEnergyStored(ForgeDirection from) {
            return 0;
        }

        @Override
        public int getMaxEnergyStored(ForgeDirection from) {
            return 0;
        }

        @Override
        public boolean canConnectEnergy(ForgeDirection from) {
            return true;
        }
    }

    private MockedStatic<FMLCommonHandler> fml;
    private MockedStatic<PacketHandler> packetHandler;
    private MockedStatic<ShellHandler> shellHandler;

    private Config previousConfig;
    private Logger previousLogger;
    private Config config;

    private WorldServer world;
    private WorldProvider provider;
    private ServerConfigurationManager configurationManager;
    private EntityPlayerMP player;

    private final List<AbstractPacket> sentToPlayer = new ArrayList<>();

    @Before
    public void setUp() throws Exception {
        this.previousConfig = Sync.config;
        this.previousLogger = Sync.logger;
        this.config = mock(Config.class);
        when(this.config.getSessionInt("shellConstructionPowerRequirement")).thenReturn(48000);
        when(this.config.getSessionInt("shellStoragePowerRequirement")).thenReturn(1000);
        when(this.config.getSessionInt("ratioRF")).thenReturn(1);
        Sync.config = this.config;
        Sync.logger = mock(Logger.class);

        ShellHandler.syncInProgress.clear();
        this.sentToPlayer.clear();

        seedLoaderInstance();

        this.fml = Mockito.mockStatic(FMLCommonHandler.class);
        this.packetHandler = Mockito.mockStatic(PacketHandler.class);
        this.shellHandler = Mockito.mockStatic(ShellHandler.class);

        FMLCommonHandler commonHandler = mock(FMLCommonHandler.class);
        MinecraftServer server = mock(MinecraftServer.class);
        this.configurationManager = mock(ServerConfigurationManager.class);
        when(commonHandler.getMinecraftServerInstance()).thenReturn(server);
        when(server.getConfigurationManager()).thenReturn(this.configurationManager);
        this.fml.when(FMLCommonHandler::instance)
            .thenReturn(commonHandler);

        this.packetHandler
            .when(() -> PacketHandler.sendToPlayer(any(), any(AbstractPacket.class), any(EntityPlayer.class)))
            .thenAnswer(invocation -> {
                this.sentToPlayer.add(invocation.getArgument(1, AbstractPacket.class));
                return null;
            });

        this.world = mock(WorldServer.class);
        this.provider = mock(WorldProvider.class);
        this.provider.dimensionId = 0;
        setField(World.class, this.world, "provider", this.provider);

        this.player = mock(EntityPlayerMP.class);
        when(this.player.isEntityAlive()).thenReturn(true);
        this.player.dimension = 0;
        this.player.posX = SHELL_X + 0.5D;
        this.player.posZ = SHELL_Z + 0.5D;
        setFinalField(
            net.minecraft.entity.Entity.class,
            this.player,
            "boundingBox",
            AxisAlignedBB.getBoundingBox(SHELL_X, SHELL_Y, SHELL_Z, SHELL_X + 1, SHELL_Y + 1, SHELL_Z + 1));
        when(this.world.getPlayerEntityByName(PLAYER_NAME)).thenReturn(this.player);
        when(this.configurationManager.func_152612_a(PLAYER_NAME)).thenReturn(this.player);
    }

    @After
    public void tearDown() {
        ShellHandler.syncInProgress.clear();
        Sync.config = this.previousConfig;
        Sync.logger = this.previousLogger;

        this.shellHandler.close();
        this.packetHandler.close();
        this.fml.close();
    }

    // ------------------------------------------------------------------ tick 60, same dimension

    @Test
    public void resyncAtSixtyTeleportsWithinTheSameDimension() {
        TestDualVertical tile = createTile(new TestDualVertical(), 0);
        tile.resyncPlayer = 61;
        this.player.dimension = 0;
        this.player.fallDistance = 4.0F;

        tile.updateEntity();

        assertEquals(60, tile.resyncPlayer);
        verify(this.player).setLocationAndAngles(SHELL_X + 0.5D, SHELL_Y, SHELL_Z + 0.5D, -180.0F, 0.0F);
        assertEquals("the player must land with no falling momentum", 0.0F, this.player.fallDistance, 0.0F);
        verify(this.configurationManager, never())
            .transferPlayerToDimension(any(EntityPlayerMP.class), anyInt(), any(Teleporter.class));

        PacketZoomCamera zoom = singlePacket(PacketZoomCamera.class);
        assertTrue("the camera must fly to the shell", zoom.zoom);
        assertEquals(SHELL_X, zoom.posX);
        assertEquals(SHELL_Y, zoom.posY);
        assertEquals(SHELL_Z, zoom.posZ);

        // Out of range neighbours: no door work and no registry churn at 60.
        verify(this.world, never()).markBlockForUpdate(anyInt(), anyInt(), anyInt());
        this.shellHandler.verify(() -> ShellHandler.removeShell(any(), any()), never());
    }

    // ------------------------------------------------------------------ tick 60, other dimension

    @Test
    public void resyncAtSixtyTransfersAcrossDimensions() {
        TestDualVertical tile = createTile(new TestDualVertical(), 0);
        tile.resyncPlayer = 61;
        this.player.dimension = 0;
        this.provider.dimensionId = -1;

        tile.updateEntity();

        ArgumentCaptor<Teleporter> teleporter = ArgumentCaptor.forClass(Teleporter.class);
        verify(this.configurationManager).transferPlayerToDimension(same(this.player), eq(-1), teleporter.capture());
        TeleporterShell shell = (TeleporterShell) teleporter.getValue();
        assertEquals(SHELL_X, shell.xPos);
        assertEquals(SHELL_Y, shell.yPos);
        assertEquals(SHELL_Z, shell.zPos);
        assertEquals(-180.0F, shell.playerYaw, 0.0F);
        assertEquals(-1, shell.dimension);

        // The implementation re-looks-up the player after the transfer; the same mock must be reused.
        verify(this.configurationManager, times(2)).func_152612_a(PLAYER_NAME);
        verify(this.world, never()).spawnEntityInWorld(any());
        assertTrue(singlePacket(PacketZoomCamera.class).zoom);
    }

    // ------------------------------------------------------------------ tick 60, dead player

    @Test
    public void resyncRevivesADeadPlayer() {
        TestDualVertical tile = createTile(new TestDualVertical(), 0);
        tile.resyncPlayer = 61;
        when(this.player.isEntityAlive()).thenReturn(false);
        this.player.isDead = true;
        this.player.dimension = 0;

        tile.updateEntity();

        verify(this.player).setHealth(20.0F);
        assertFalse("a revived player must not stay flagged as dead", this.player.isDead);
        verify(this.player).extinguish();
        verify(this.player).setLocationAndAngles(SHELL_X + 0.5D, SHELL_Y, SHELL_Z + 0.5D, -180.0F, 0.0F);
        verify(this.world, never()).markBlockForUpdate(anyInt(), anyInt(), anyInt());
    }

    // ------------------------------------------------------------------ tick 60 with nobody online

    @Test
    public void resyncAtSixtyIsInertWhenThePlayerIsOffline() {
        TestDualVertical tile = createTile(new TestDualVertical(), 0);
        tile.resyncPlayer = 61;
        when(this.configurationManager.func_152612_a(PLAYER_NAME)).thenReturn(null);

        tile.updateEntity();

        assertEquals(60, tile.resyncPlayer);
        assertTrue("an offline player receives no camera packet", this.sentToPlayer.isEmpty());
        verify(this.world, never()).markBlockForUpdate(anyInt(), anyInt(), anyInt());
    }

    // ------------------------------------------------------------------ tick 40

    @Test
    public void resyncAtFortyOpensTheDoorAndMarksTheBlock() {
        TileEntityShellStorage tile = createStorage();
        tile.resyncPlayer = 41;

        tile.updateEntity();

        assertTrue("the shell is claimed the moment the door opens", tile.occupied);
        assertEquals(40, tile.occupationTime);
        assertTrue("the door animation starts", tile.vacating);
        verify(this.world, times(1)).markBlockForUpdate(SHELL_X, SHELL_Y + 1, SHELL_Z);
        verify(this.world, times(1)).markBlockForUpdate(SHELL_X, SHELL_Y, SHELL_Z);
        assertEquals(40, tile.resyncPlayer);
        this.shellHandler.verify(() -> ShellHandler.removeShell(any(), any()), never());
    }

    // ------------------------------------------------------------------ tick 30

    @Test
    public void resyncAtThirtyAppliesTheSnapshot() {
        TestDualVertical tile = createTile(new TestDualVertical(), 0);
        tile.resyncPlayer = 31;
        tile.setPlayerNBT(snapshotTag());

        NBTTagCompound persistentData = new NBTTagCompound();
        when(this.player.getEntityData()).thenReturn(persistentData);
        InventoryEnderChest enderChest = mock(InventoryEnderChest.class);
        NBTTagList enderTag = new NBTTagList();
        NBTTagCompound enderEntry = new NBTTagCompound();
        enderEntry.setString("EnderItems", "kept");
        enderTag.appendTag(enderEntry);
        when(enderChest.saveInventoryToNBT()).thenReturn(enderTag);
        when(this.player.getInventoryEnderChest()).thenReturn(enderChest);
        setFinalField(EntityPlayerMP.class, this.player, "theItemInWorldManager", mock(ItemInWorldManager.class));
        when(this.player.theItemInWorldManager.getGameType()).thenReturn(GameType.CREATIVE);

        tile.updateEntity();

        verify(this.player).clearActivePotions();
        verify(enderChest).saveInventoryToNBT();
        assertSame(
            "the ender chest is written back into the snapshot",
            enderTag,
            tile.getPlayerNBT()
                .getTag("EnderItems"));
        verify(this.player).readFromNBT(tile.getPlayerNBT());
        verify(this.player.theItemInWorldManager).initializeGameType(GameType.SURVIVAL);

        PacketNBT nbt = singlePacket(PacketNBT.class);
        assertSame("the client receives the restored snapshot", tile.getPlayerNBT(), nbt.tag);

        verify(this.world, never()).markBlockForUpdate(anyInt(), anyInt(), anyInt());
        verify(this.configurationManager, never())
            .transferPlayerToDimension(any(EntityPlayerMP.class), anyInt(), any(Teleporter.class));
    }

    @Test
    public void keepInventoryOnSyncCarriesThePlayerInventoryIntoTheSnapshot() {
        when(this.config.getInt("keepInventoryOnSync")).thenReturn(1);
        TestDualVertical tile = createTile(new TestDualVertical(), 0);
        tile.resyncPlayer = 31;
        tile.setPlayerNBT(snapshotTag());
        prepareSnapshotRestore();

        InventoryPlayer inventory = mock(InventoryPlayer.class);
        inventory.currentItem = 4;
        NBTTagList carried = new NBTTagList();
        NBTTagCompound carriedEntry = new NBTTagCompound();
        carriedEntry.setString("Carried", "kept");
        carried.appendTag(carriedEntry);
        when(inventory.writeToNBT(any(NBTTagList.class))).thenReturn(carried);
        setFinalField(EntityPlayer.class, this.player, "inventory", inventory);

        tile.updateEntity();

        assertSame(
            "the carried inventory replaces the shell snapshot",
            carried,
            tile.getPlayerNBT()
                .getTag("Inventory"));
        assertEquals(
            4,
            tile.getPlayerNBT()
                .getInteger("SelectedItemSlot"));
        ArgumentCaptor<NBTTagCompound> readTag = ArgumentCaptor.forClass(NBTTagCompound.class);
        verify(this.player).readFromNBT(readTag.capture());
        assertSame(
            carried,
            readTag.getValue()
                .getTag("Inventory"));
        assertEquals(
            4,
            readTag.getValue()
                .getInteger("SelectedItemSlot"));
    }

    @Test
    public void keepInventoryOnSyncDisabledLeavesTheSnapshotUntouched() {
        when(this.config.getInt("keepInventoryOnSync")).thenReturn(0);
        TestDualVertical tile = createTile(new TestDualVertical(), 0);
        tile.resyncPlayer = 31;
        NBTTagCompound snapshot = snapshotTag();
        NBTTagCompound originalInventory = (NBTTagCompound) snapshot.getTag("Inventory");
        tile.setPlayerNBT(snapshot);
        prepareSnapshotRestore();

        InventoryPlayer inventory = mock(InventoryPlayer.class);
        inventory.currentItem = 4;
        setFinalField(EntityPlayer.class, this.player, "inventory", inventory);

        tile.updateEntity();

        assertSame(
            "a disabled option must leave the stored inventory alone",
            originalInventory,
            tile.getPlayerNBT()
                .getTag("Inventory"));
        assertEquals(
            0,
            tile.getPlayerNBT()
                .getInteger("SelectedItemSlot"));
        verify(inventory, never()).writeToNBT(any(NBTTagList.class));
    }

    // ------------------------------------------------------------------ tick 25

    @Test
    public void resyncAtTwentyFiveClearsTheInProgressMarker() {
        TestDualVertical tile = createTile(new TestDualVertical(), 0);
        tile.resyncPlayer = 26;
        ShellHandler.syncInProgress.put(PLAYER_NAME, tile);
        TestDualVertical other = createTile(new TestDualVertical(), 0);
        ShellHandler.syncInProgress.put("Bob", other);

        tile.updateEntity();

        assertFalse("the player is no longer mid sync", ShellHandler.syncInProgress.containsKey(PLAYER_NAME));
        assertTrue("other players keep their marker", ShellHandler.syncInProgress.containsKey("Bob"));
        verify(this.world, never()).markBlockForUpdate(anyInt(), anyInt(), anyInt());
    }

    // ------------------------------------------------------------------ tick 0

    @Test
    public void resyncAtZeroUnregistersTheShell() {
        TileEntityShellStorage tile = createStorage();
        tile.resyncPlayer = 1;

        tile.updateEntity();

        assertEquals(0, tile.resyncPlayer);
        this.shellHandler.verify(() -> ShellHandler.removeShell(PLAYER_NAME, tile));
        assertTrue("the finished shell is occupied again", tile.occupied);
        verify(this.world, never()).markBlockForUpdate(SHELL_X, SHELL_Y + 1, SHELL_Z);
    }

    // ------------------------------------------------------------------ tick -10

    @Test
    public void resyncAtMinusTenMarksTheStorageOccupied() {
        TileEntityShellStorage tile = createStorage();
        assertFalse(tile.occupied);
        tile.resyncPlayer = -9;

        tile.updateEntity();

        assertEquals(-10, tile.resyncPlayer);
        assertTrue("the countdown stop claims the storage", tile.occupied);
        this.shellHandler.verify(() -> ShellHandler.removeShell(any(), any()), never());
        assertTrue(this.sentToPlayer.isEmpty());
    }

    // ------------------------------------------------------------------ countdown from one

    @Test
    public void resyncCountsDownFromOne() {
        TestDualVertical tile = createTile(new TestDualVertical(), 0);
        tile.resyncPlayer = 1;

        tile.updateEntity();

        assertEquals(0, tile.resyncPlayer);
        this.shellHandler.verify(() -> ShellHandler.removeShell(PLAYER_NAME, tile));
        verify(this.world, never()).markBlockForUpdate(anyInt(), anyInt(), anyInt());
        assertTrue(this.sentToPlayer.isEmpty());
    }

    // ------------------------------------------------------------------ timeline constants

    @Test
    public void resyncTimelineConstantsMatchTheDocumentedSequence() {
        assertEquals(120, TileEntityDualVertical.RESYNC_START);
        assertEquals(60, TileEntityDualVertical.RESYNC_ARRIVE);
        assertEquals(40, TileEntityDualVertical.RESYNC_DOOR);
        assertEquals(30, TileEntityDualVertical.RESYNC_SNAPSHOT);
        assertEquals(25, TileEntityDualVertical.RESYNC_MARKER);
        assertEquals(0, TileEntityDualVertical.RESYNC_DONE);
        assertEquals(-10, TileEntityDualVertical.RESYNC_ABORT);
    }

    // ------------------------------------------------------------------ helpers

    /** Supplies the mocks the tick-30 snapshot restore touches before {@code readFromNBT}. */
    private void prepareSnapshotRestore() {
        when(this.player.getEntityData()).thenReturn(new NBTTagCompound());
        InventoryEnderChest enderChest = mock(InventoryEnderChest.class);
        when(enderChest.saveInventoryToNBT()).thenReturn(new NBTTagList());
        when(this.player.getInventoryEnderChest()).thenReturn(enderChest);
        setFinalField(EntityPlayerMP.class, this.player, "theItemInWorldManager", mock(ItemInWorldManager.class));
        when(this.player.theItemInWorldManager.getGameType()).thenReturn(GameType.CREATIVE);
    }

    private TestDualVertical createTile(TestDualVertical tile, int face) {
        tile.setWorldObj(this.world);
        tile.xCoord = SHELL_X;
        tile.yCoord = SHELL_Y;
        tile.zCoord = SHELL_Z;
        tile.face = face;
        tile.setPlayerName(PLAYER_NAME);
        tile.top = false;
        return tile;
    }

    private TileEntityShellStorage createStorage() {
        TileEntityShellStorage tile = new TileEntityShellStorage();
        tile.setWorldObj(this.world);
        tile.xCoord = SHELL_X;
        tile.yCoord = SHELL_Y;
        tile.zCoord = SHELL_Z;
        tile.face = 0;
        tile.setPlayerName(PLAYER_NAME);
        tile.top = false;
        // Keeps the storage override's power branches inert so only the base countdown is observed.
        tile.hasPower = false;
        return tile;
    }

    /** A snapshot that already carries an inventory, so the unmockable dummy-player branch is skipped. */
    private static NBTTagCompound snapshotTag() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("Inventory", new NBTTagCompound());
        tag.setInteger("sync_playerGameMode", GameType.SURVIVAL.getID());
        return tag;
    }

    private <T extends AbstractPacket> T singlePacket(Class<T> type) {
        List<T> matching = new ArrayList<>();
        for (AbstractPacket packet : this.sentToPlayer) {
            if (type.isInstance(packet)) {
                matching.add(type.cast(packet));
            }
        }
        assertEquals("exactly one " + type.getSimpleName() + " must be sent", 1, matching.size());
        return matching.get(0);
    }

    /**
     * FML's static initializer builds a ModClassLoader from its own class loader, which only works inside a
     * LaunchClassLoader. Seeding Loader.instance with a mock keeps FMLCommonHandler initializable so it can be
     * statically mocked.
     */
    private static void seedLoaderInstance() throws Exception {
        Loader loader = mock(Loader.class);
        when(loader.getCallableCrashInformation()).thenReturn(mock(ICrashCallable.class));
        setField(Loader.class, null, "instance", loader);
    }

    private static void setField(Class<?> owner, Object target, String name, Object value) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    /** Sets a public final instance field (for example {@code Entity.boundingBox}) that cannot be assigned directly. */
    private static void setFinalField(Class<?> owner, Object target, String name, Object value) {
        try {
            setField(owner, target, name, value);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to set final field " + name, e);
        }
    }
}
