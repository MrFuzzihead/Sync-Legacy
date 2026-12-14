package com.mrfuzzihead.sync.tileentity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import org.apache.logging.log4j.Logger;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.InOrder;

import com.mrfuzzihead.sync.common.Sync;
import com.mrfuzzihead.sync.common.tileentity.TileEntityDualVertical;

import ichun.common.core.config.Config;

/**
 * Behavior tests for the shared dual vertical base tile entity: defaults, null tolerant accessors, reset and
 * NBT persistence (including the intentional blanks written while a player is being saved).
 */
public class TileEntityDualVerticalTest {

    /** Minimal concrete subclass; the base class leaves the CoFH energy contract to its subclasses. */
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

    private Config previousConfig;

    private Logger previousLogger;

    private Config config;

    private World world;

    @Before
    public void setUp() {
        this.previousConfig = Sync.config;
        this.previousLogger = Sync.logger;
        this.config = mock(Config.class);
        when(this.config.getSessionInt("shellConstructionPowerRequirement")).thenReturn(48000);
        when(this.config.getInt("shellStoragePowerRequirement")).thenReturn(0);
        Sync.config = this.config;
        Sync.logger = mock(Logger.class);
        this.world = mock(World.class);
        registerTileEntityMapping();
    }

    private void registerTileEntityMapping() {
        try {
            TileEntity.addMapping(TestDualVertical.class, "Sync_TestDualVertical");
        } catch (IllegalArgumentException ignored) {
            // Another suite already registered this tile entity under the same id; the mapping is module wide.
        }
    }

    @After
    public void tearDown() {
        Sync.config = this.previousConfig;
        Sync.logger = this.previousLogger;
    }

    private TestDualVertical createTile(int x, int y, int z) {
        TestDualVertical tile = new TestDualVertical();
        tile.setWorldObj(this.world);
        tile.xCoord = x;
        tile.yCoord = y;
        tile.zCoord = z;
        return tile;
    }

    private static void setField(Object target, String name, Object value) {
        try {
            Field field = TileEntityDualVertical.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("unable to set field " + name, e);
        }
    }

    private static int getIntField(Object target, String name) {
        try {
            Field field = TileEntityDualVertical.class.getDeclaredField(name);
            field.setAccessible(true);
            return field.getInt(target);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("unable to read field " + name, e);
        }
    }

    private static NBTTagCompound getTagField(Object target, String name) {
        try {
            Field field = TileEntityDualVertical.class.getDeclaredField(name);
            field.setAccessible(true);
            return (NBTTagCompound) field.get(target);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("unable to read field " + name, e);
        }
    }

    @Test
    public void constructorUsesNeutralDefaults() {
        TestDualVertical tile = new TestDualVertical();

        assertEquals(0, tile.face);
        assertFalse(tile.top);
        assertFalse(tile.vacating);
        assertFalse(tile.isHomeUnit);
        assertFalse(tile.resync);
        assertEquals(0, getIntField(tile, "powReceived"));
        assertEquals(0, getIntField(tile, "rfIntake"));
        assertNotNull(getTagField(tile, "playerNBT"));
        assertTrue(getTagField(tile, "playerNBT").hasNoTags());
        assertEquals(0, tile.resyncPlayer);
        assertEquals(0, tile.canSavePlayer);
        assertNull(tile.pair);
        assertNull(tile.resyncOrigin);
        assertEquals("", tile.getPlayerName());
        assertEquals("", tile.getName());
    }

    @Test
    public void setupStoresPairTopAndFace() {
        TestDualVertical bottom = createTile(1, 64, 1);
        TestDualVertical top = createTile(1, 65, 1);

        top.setup(bottom, true, 3);

        assertSame(bottom, top.pair);
        assertTrue(top.top);
        assertEquals(3, top.face);
        assertFalse(bottom.top);
    }

    @Test
    public void setPlayerNameTreatsNullAsEmpty() {
        TestDualVertical tile = createTile(0, 0, 0);

        tile.setPlayerName("Alice");
        assertEquals("Alice", tile.getPlayerName());

        tile.setPlayerName(null);
        assertEquals("", tile.getPlayerName());
    }

    @Test
    public void setNameTreatsNullAsEmpty() {
        TestDualVertical tile = createTile(0, 0, 0);

        tile.setName("Storage Unit");
        assertEquals("Storage Unit", tile.getName());

        tile.setName(null);
        assertEquals("", tile.getName());
    }

    @Test
    public void setPlayerNbtTreatsNullAsEmptyTag() {
        TestDualVertical tile = createTile(0, 0, 0);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("Inventory", "data");

        tile.setPlayerNBT(tag);
        assertSame(tag, tile.getPlayerNBT());

        tile.setPlayerNBT(null);
        assertNotNull(tile.getPlayerNBT());
        assertTrue(
            tile.getPlayerNBT()
                .hasNoTags());
    }

    @Test
    public void accessorsRepairExternallyNulledFields() {
        TestDualVertical tile = createTile(0, 0, 0);
        setField(tile, "playerName", null);
        setField(tile, "name", null);
        setField(tile, "playerNBT", null);

        assertEquals("", tile.getPlayerName());
        assertEquals("", tile.getName());
        assertNotNull(tile.getPlayerNBT());
        assertTrue(
            tile.getPlayerNBT()
                .hasNoTags());
    }

    @Test
    public void resetClearsPlayerState() {
        TestDualVertical tile = createTile(0, 0, 0);
        TestDualVertical origin = createTile(0, 1, 0);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("Inventory", "data");
        tile.setPlayerName("Alice");
        tile.setPlayerNBT(tag);
        tile.resyncOrigin = origin;

        tile.reset();

        assertEquals("", tile.getPlayerName());
        assertTrue(
            tile.getPlayerNBT()
                .hasNoTags());
        assertNull(tile.resyncOrigin);
    }

    @Test
    public void writeAndReadFromNbtRoundTripsState() {
        TestDualVertical tile = createTile(4, 65, -7);
        tile.top = true;
        tile.face = 2;
        tile.vacating = true;
        tile.isHomeUnit = true;
        tile.setPlayerName("Alice");
        tile.setName("Home");
        setField(tile, "rfIntake", 321);
        NBTTagCompound playerNbt = new NBTTagCompound();
        playerNbt.setString("Inventory", "kept");
        playerNbt.setInteger("XpLevel", 12);
        tile.setPlayerNBT(playerNbt);

        NBTTagCompound tag = new NBTTagCompound();
        tile.writeToNBT(tag);

        TestDualVertical loaded = new TestDualVertical();
        loaded.readFromNBT(tag);

        assertTrue(loaded.top);
        assertEquals(2, loaded.face);
        assertTrue(loaded.vacating);
        assertTrue(loaded.isHomeUnit);
        assertEquals("Alice", loaded.getPlayerName());
        assertEquals("Home", loaded.getName());
        assertEquals(321, getIntField(loaded, "rfIntake"));
        assertEquals(
            "kept",
            loaded.getPlayerNBT()
                .getString("Inventory"));
        assertEquals(
            12,
            loaded.getPlayerNBT()
                .getInteger("XpLevel"));
        assertTrue("reading NBT must request a resync", loaded.resync);
        assertEquals(4, loaded.xCoord);
        assertEquals(65, loaded.yCoord);
        assertEquals(-7, loaded.zCoord);
    }

    @Test
    public void writeToNbtKeepsOwnerAndInventoryWhileSavingIsSuppressed() {
        TestDualVertical tile = createTile(0, 64, 0);
        tile.setPlayerName("Alice");
        tile.setName("Home");
        NBTTagCompound playerNbt = new NBTTagCompound();
        playerNbt.setString("Inventory", "kept");
        tile.setPlayerNBT(playerNbt);
        tile.canSavePlayer = 5;

        NBTTagCompound tag = new NBTTagCompound();
        tile.writeToNBT(tag);

        assertEquals("Alice", tag.getString("playerName"));
        assertEquals(
            "kept",
            tag.getCompoundTag("playerNBT")
                .getString("Inventory"));
        assertEquals("Home", tag.getString("name"));
    }

    @Test
    public void nbtRoundTripPreservesOwnerAndInventoryWithASavePending() {
        TestDualVertical tile = createTile(0, 64, 0);
        tile.setPlayerName("Alice");
        tile.setName("Home");
        NBTTagCompound playerNbt = new NBTTagCompound();
        playerNbt.setString("Inventory", "kept");
        tile.setPlayerNBT(playerNbt);
        tile.canSavePlayer = 5;

        NBTTagCompound tag = new NBTTagCompound();
        tile.writeToNBT(tag);

        TestDualVertical loaded = new TestDualVertical();
        loaded.readFromNBT(tag);

        assertEquals("Alice", loaded.getPlayerName());
        assertEquals(
            "kept",
            loaded.getPlayerNBT()
                .getString("Inventory"));
        assertEquals("Home", loaded.getName());
    }

    @Test
    public void descriptionTagOmitsPlayerNbtAndKeepsTheRenderedFields() {
        TestDualVertical tile = createTile(3, 64, -5);
        tile.setPlayerName("Alice");
        tile.setName("Home");
        tile.top = true;
        tile.face = 2;
        tile.vacating = true;
        tile.isHomeUnit = true;
        NBTTagCompound playerNbt = new NBTTagCompound();
        playerNbt.setString("Inventory", "kept");
        tile.setPlayerNBT(playerNbt);

        NBTTagCompound tag = descriptionTag(tile);

        assertFalse("the description tag must not ship the stored inventory", tag.hasKey("playerNBT"));
        assertEquals("Alice", tag.getString("playerName"));
        assertEquals("Home", tag.getString("name"));
        assertTrue(tag.getBoolean("top"));
        assertEquals(2, tag.getInteger("face"));
        assertTrue(tag.getBoolean("vacating"));
        assertTrue(tag.getBoolean("isHomeUnit"));
    }

    @Test
    public void descriptionTagKeepsTheBaseKeysTheClientRebuildsFrom() {
        TestDualVertical tile = createTile(3, 64, -5);

        NBTTagCompound tag = descriptionTag(tile);

        // TileEntity.readFromNBT restores x/y/z and createAndLoadEntity needs the id, so the slim tag cannot drop them.
        assertEquals(3, tag.getInteger("x"));
        assertEquals(64, tag.getInteger("y"));
        assertEquals(-5, tag.getInteger("z"));
        assertEquals("Sync_TestDualVertical", tag.getString("id"));
    }

    @Test
    public void descriptionTagDecodesWithoutAnInventory() {
        TestDualVertical source = createTile(3, 64, -5);
        source.setPlayerName("Alice");

        TestDualVertical decoded = new TestDualVertical();
        decoded.readFromNBT(descriptionTag(source));

        assertEquals("Alice", decoded.getPlayerName());
        assertTrue(
            "the client must end up with an empty inventory, not a stale one",
            decoded.getPlayerNBT()
                .hasNoTags());
        assertEquals("the coordinates come back from the base keys", 3, decoded.xCoord);
        assertEquals(64, decoded.yCoord);
        assertEquals(-5, decoded.zCoord);
    }

    @Test
    public void diskTagKeepsTheInventoryWhileTheDescriptionTagDropsIt() {
        TestDualVertical tile = createTile(0, 64, 0);
        NBTTagCompound playerNbt = new NBTTagCompound();
        playerNbt.setString("Inventory", "kept");
        tile.setPlayerNBT(playerNbt);

        NBTTagCompound disk = new NBTTagCompound();
        tile.writeToNBT(disk);

        assertEquals(
            "a save must still persist the stored inventory",
            "kept",
            disk.getCompoundTag("playerNBT")
                .getString("Inventory"));
        assertFalse(descriptionTag(tile).hasKey("playerNBT"));
    }

    private static NBTTagCompound descriptionTag(TileEntityDualVertical tile) {
        return tile.createDescriptionTag();
    }

    @Test
    public void facingYawMatchesThePlacementFaces() {
        assertEquals(-180.0F, TileEntityDualVertical.facingYaw(0), 0.0F);
        assertEquals(-90.0F, TileEntityDualVertical.facingYaw(1), 0.0F);
        assertEquals(0.0F, TileEntityDualVertical.facingYaw(2), 0.0F);
        assertEquals(90.0F, TileEntityDualVertical.facingYaw(3), 0.0F);

        TestDualVertical tile = createTile(0, 64, 0);
        tile.face = 3;
        assertEquals(90.0F, tile.getFacingYaw(), 0.0F);
    }

    @Test
    public void markPairForUpdateMarksBothHalves() {
        TestDualVertical bottom = createTile(4, 64, 4);
        bottom.markPairForUpdate();
        verify(this.world, times(1)).markBlockForUpdate(4, 64, 4);
        verify(this.world, times(1)).markBlockForUpdate(4, 65, 4);

        TestDualVertical top = createTile(4, 65, 4);
        World topWorld = mock(World.class);
        top.setWorldObj(topWorld);
        top.top = true;
        top.markPairForUpdate();
        verify(topWorld, times(1)).markBlockForUpdate(4, 65, 4);
        verify(topWorld, times(1)).markBlockForUpdate(4, 64, 4);
    }

    @Test
    public void updateHelpersTolerateANullWorld() {
        TestDualVertical tile = createTile(4, 64, 4);
        tile.setWorldObj(null);

        tile.markPairForUpdate();
        tile.notifyBlockUpdate();
        TileEntityDualVertical.markPairForUpdate((TileEntityDualVertical) null);
        TileEntityDualVertical.markPairForUpdate((net.minecraft.world.World) null, 0, 0, 0, false);
    }

    @Test
    public void notifyBlockUpdateNotifiesTheBlockState() {
        TestDualVertical tile = createTile(4, 64, 4);

        tile.notifyBlockUpdate();

        verify(this.world, times(1)).func_147453_f(4, 64, 4, null);
    }

    @Test
    public void getBuildProgressIsZeroWithoutPlayerAndConfigValueOtherwise() {
        TestDualVertical tile = createTile(0, 0, 0);

        assertEquals(0.0F, tile.getBuildProgress(), 0.0F);

        tile.setPlayerName("Alice");
        assertEquals(48000.0F, tile.getBuildProgress(), 0.0F);
    }

    @Test
    public void keepInventoryIsRestoredWhenTheSnapshotThrows() {
        GameRules rules = mock(GameRules.class);
        when(rules.getGameRuleBooleanValue("keepInventory")).thenReturn(true);
        when(this.world.getGameRules()).thenReturn(rules);

        try {
            withKeepInventoryDisabled(this.world, () -> { throw new IllegalStateException("boom"); });
            fail("the action exception must propagate");
        } catch (IllegalStateException e) {
            assertEquals("boom", e.getMessage());
        }

        verify(rules).setOrCreateGameRule("keepInventory", "false");
        verify(rules).setOrCreateGameRule("keepInventory", "true");
    }

    @Test
    public void keepInventoryIsRestoredOnTheHappyPath() {
        GameRules rules = mock(GameRules.class);
        when(rules.getGameRuleBooleanValue("keepInventory")).thenReturn(true);
        when(this.world.getGameRules()).thenReturn(rules);
        final boolean[] ran = { false };

        withKeepInventoryDisabled(this.world, () -> ran[0] = true);

        assertTrue("the wrapped action must run", ran[0]);
        InOrder order = inOrder(rules);
        order.verify(rules)
            .setOrCreateGameRule("keepInventory", "false");
        order.verify(rules)
            .setOrCreateGameRule("keepInventory", "true");
    }

    @Test
    public void keepInventoryStaysFalseWhenItWasAlreadyFalse() {
        GameRules rules = mock(GameRules.class);
        when(rules.getGameRuleBooleanValue("keepInventory")).thenReturn(false);
        when(this.world.getGameRules()).thenReturn(rules);
        final boolean[] ran = { false };

        withKeepInventoryDisabled(this.world, () -> ran[0] = true);

        assertTrue(ran[0]);
        InOrder order = inOrder(rules);
        // Already false, so the seam sets it false and restores false: two identical calls, never "true".
        order.verify(rules, times(2))
            .setOrCreateGameRule("keepInventory", "false");
        verify(rules, never()).setOrCreateGameRule("keepInventory", "true");
    }

    /**
     * The seam is package-private in the production package, so the test reaches it reflectively.
     */
    private static void withKeepInventoryDisabled(World targetWorld, Runnable action) {
        try {
            Method method = TileEntityDualVertical.class
                .getDeclaredMethod("withKeepInventoryDisabled", World.class, Runnable.class);
            method.setAccessible(true);
            method.invoke(null, targetWorld, action);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            if (cause instanceof Error) {
                throw (Error) cause;
            }
            throw new AssertionError("unexpected checked exception from the seam", cause);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("TileEntityDualVertical.withKeepInventoryDisabled is not callable", e);
        }
    }
}
