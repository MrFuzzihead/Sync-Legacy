package com.mrfuzzihead.sync.common;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.WorldInfo;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.ForgeChunkManager.Ticket;

import org.apache.logging.log4j.Logger;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.google.common.collect.ImmutableList;
import com.mrfuzzihead.sync.common.core.ChunkLoadHandler;
import com.mrfuzzihead.sync.common.core.ServerTaskQueue;
import com.mrfuzzihead.sync.common.shell.ShellHandler;
import com.mrfuzzihead.sync.common.tileentity.TileEntityDualVertical;

import cpw.mods.fml.common.event.FMLInterModComms.IMCEvent;
import cpw.mods.fml.common.event.FMLInterModComms.IMCMessage;
import ichun.common.core.config.Config;

/**
 * Lifecycle coverage for {@link Sync}: the hardcore-mode session mapping written by {@code serverStarted}, the
 * shutdown teardown and the IMC treadmill validation.
 * <p>
 * The mode mapping lives in {@code Sync.applySessionHardMode(Config)} precisely so it can be tested here: the
 * {@code mapHardmodeRecipe()} tail needs {@code CraftingManager}, whose static initializer builds the vanilla recipes
 * and cannot run without FML's item registry.
 */
public class SyncLifecycleTest {

    private MockedStatic<DimensionManager> dimensionManager;

    private Config config;
    private Config originalConfig;
    private Logger originalLogger;

    @Before
    public void setUp() {
        originalConfig = Sync.config;
        originalLogger = Sync.logger;

        dimensionManager = Mockito.mockStatic(DimensionManager.class);

        config = mock(Config.class);
        Sync.config = config;
        Sync.logger = mock(Logger.class);

        ShellHandler.playerShells.clear();
        ShellHandler.syncInProgress.clear();
        ChunkLoadHandler.shellTickets.clear();
        ServerTaskQueue.clear();
    }

    @After
    public void tearDown() {
        ShellHandler.playerShells.clear();
        ShellHandler.syncInProgress.clear();
        ChunkLoadHandler.shellTickets.clear();
        ServerTaskQueue.clear();

        Sync.config = originalConfig;
        Sync.logger = originalLogger;

        dimensionManager.close();
    }

    // ------------------------------------------------------------------ serverStarted

    @Test
    public void serverStartedMapsHardModeOffForModeZero() {
        when(config.getSessionInt("hardcoreMode")).thenReturn(0);

        Sync.applySessionHardMode(config);

        assertEquals(Integer.valueOf(0), hardModeWrittenToSession());
        dimensionManager.verifyNoInteractions();
    }

    @Test
    public void serverStartedMapsHardModeOnForModeOne() {
        when(config.getSessionInt("hardcoreMode")).thenReturn(1);

        Sync.applySessionHardMode(config);

        assertEquals(Integer.valueOf(1), hardModeWrittenToSession());
        dimensionManager.verifyNoInteractions();
    }

    @Test
    public void serverStartedUsesTheWorldOnlyForModeTwo() {
        when(config.getSessionInt("hardcoreMode")).thenReturn(2);

        WorldServer world = mock(WorldServer.class);
        WorldInfo worldInfo = mock(WorldInfo.class);
        when(world.getWorldInfo()).thenReturn(worldInfo);
        dimensionManager.when(() -> DimensionManager.getWorld(0))
            .thenReturn(world);

        when(worldInfo.isHardcoreModeEnabled()).thenReturn(true);
        Sync.applySessionHardMode(config);
        assertEquals(Integer.valueOf(1), hardModeWrittenToSession());

        Mockito.clearInvocations(config);
        when(worldInfo.isHardcoreModeEnabled()).thenReturn(false);
        Sync.applySessionHardMode(config);
        assertEquals(Integer.valueOf(0), hardModeWrittenToSession());
        dimensionManager.verify(() -> DimensionManager.getWorld(0), times(2));
    }

    @Test
    public void serverStartedResetsTheSessionBeforeWritingTheMode() {
        when(config.getSessionInt("hardcoreMode")).thenReturn(1);

        Sync.applySessionHardMode(config);

        InOrder order = inOrder(config);
        order.verify(config)
            .resetSession();
        order.verify(config)
            .updateSession(eq("hardMode"), any());
    }

    // ------------------------------------------------------------------ serverStopped

    @Test
    public void serverStoppedClearsEveryRegistry() {
        ShellHandler.playerShells.put("Alice", mock(TileEntityDualVertical.class));
        ShellHandler.syncInProgress.put("Alice", mock(TileEntityDualVertical.class));
        ChunkLoadHandler.shellTickets.put(mock(TileEntityDualVertical.class), mock(Ticket.class));
        ServerTaskQueue.enqueue(() -> {});

        new Sync().serverStopped(null);

        assertTrue(ShellHandler.playerShells.isEmpty());
        assertTrue(ShellHandler.syncInProgress.isEmpty());
        assertTrue(ChunkLoadHandler.shellTickets.isEmpty());
        assertEquals(0, ServerTaskQueue.size());
    }

    // ------------------------------------------------------------------ processIMC

    @Test
    public void processIMCRejectsMalformedMessages() throws Exception {
        Map<Class, Integer> before = new HashMap<>(Sync.treadmillEntityHashMap);

        new Sync().processIMC(
            imcEvent(
                imcMessage("treadmill", "net.minecraft.entity.passive.EntityPig:2:3"),
                imcMessage("treadmill", "net.minecraft.entity.passive.EntityPig:notANumber"),
                imcMessage("treadmill", "no.such.Class:2")));

        assertEquals("malformed payloads must not register anything", before, Sync.treadmillEntityHashMap);
    }

    // ------------------------------------------------------------------ helpers

    /** {@code updateSession("hardMode", x)} carries an autoboxed {@link Integer}; returns it for comparison. */
    private Object hardModeWrittenToSession() {
        ArgumentCaptor<Object> value = ArgumentCaptor.forClass(Object.class);
        verify(config).updateSession(eq("hardMode"), value.capture());
        return value.getValue();
    }

    private static IMCMessage imcMessage(String key, String value) throws Exception {
        Constructor<IMCMessage> constructor = IMCMessage.class.getDeclaredConstructor(String.class, Object.class);
        constructor.setAccessible(true);
        return constructor.newInstance(key, value);
    }

    private static IMCEvent imcEvent(IMCMessage... messages) throws Exception {
        IMCEvent event = new IMCEvent();
        Field currentList = IMCEvent.class.getDeclaredField("currentList");
        currentList.setAccessible(true);
        currentList.set(event, ImmutableList.copyOf(messages));
        return event;
    }
}
