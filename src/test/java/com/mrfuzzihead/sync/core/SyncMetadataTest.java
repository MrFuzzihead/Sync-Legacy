package com.mrfuzzihead.sync.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.passive.EntityChicken;
import net.minecraft.entity.passive.EntityOcelot;
import net.minecraft.entity.passive.EntityPig;
import net.minecraft.entity.passive.EntityTameable;
import net.minecraft.entity.passive.EntityWolf;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.mrfuzzihead.sync.api.SyncAPI;
import com.mrfuzzihead.sync.common.Sync;

import cpw.mods.fml.common.Mod;

/**
 * Pins the metadata that FML resolves by name at runtime: the modid, the {@code @Instance} name, and the IMC payloads
 * sent to AE2 and Waila. Those payloads are plain strings, so a repackage silently breaks the integration unless a
 * test asserts that they still resolve to real classes and methods.
 */
public class SyncMetadataTest {

    private Map<Class<? extends EntityLiving>, Integer> savedTreadmillEntities;

    @Before
    public void setUp() {
        savedTreadmillEntities = new HashMap<>(Sync.treadmillEntityHashMap);
    }

    @After
    public void tearDown() {
        Sync.treadmillEntityHashMap.clear();
        Sync.treadmillEntityHashMap.putAll(savedTreadmillEntities);
    }

    @Test
    public void modAnnotationDeclaresLowercaseSyncId() {
        Mod mod = Sync.class.getAnnotation(Mod.class);

        assertNotNull("@Mod must be present on Sync", mod);
        assertEquals("sync", mod.modid());
        assertEquals(Sync.MOD_ID, mod.modid());
    }

    @Test
    public void instanceAnnotationMatchesTheModId() throws Exception {
        Field instanceField = Sync.class.getField("instance");
        Mod.Instance instanceAnnotation = instanceField.getAnnotation(Mod.Instance.class);

        assertNotNull("@Instance must be present on Sync.instance", instanceAnnotation);
        assertEquals("sync", instanceAnnotation.value());
        assertEquals(Sync.MOD_ID, instanceAnnotation.value());
    }

    @Test
    public void acceptableRemoteVersionsIsOpen() {
        Mod mod = Sync.class.getAnnotation(Mod.class);

        assertNotNull("@Mod must be present on Sync", mod);
        assertEquals(
            "acceptableRemoteVersions must stay open: dev builds use git-hash versions, so any range rejects them",
            "*",
            mod.acceptableRemoteVersions());
    }

    @Test
    public void dependenciesDeclareTheOptionalMorphIntegration() {
        Mod mod = Sync.class.getAnnotation(Mod.class);

        assertNotNull("@Mod must be present on Sync", mod);
        String dependencies = mod.dependencies();

        assertTrue(
            "dependencies must hard-require iChunUtil: " + dependencies,
            dependencies.contains("required-after:iChunUtil"));
        assertTrue("dependencies must order after CoFHCore: " + dependencies, dependencies.contains("after:CoFHCore"));
        assertTrue("dependencies must order after Waila: " + dependencies, dependencies.contains("after:Waila"));
        assertTrue("dependencies must order after Morph: " + dependencies, dependencies.contains("after:Morph"));
    }

    @Test
    public void wailaImcPayloadResolvesToAStaticRegistrationMethod() throws Exception {
        String payload = Sync.WAILA_REGISTER_PAYLOAD;

        int lastDot = payload.lastIndexOf('.');
        assertTrue("payload must contain a package, class and method: " + payload, lastDot > 0);

        String className = payload.substring(0, lastDot);
        String methodName = payload.substring(lastDot + 1);

        assertEquals("com.mrfuzzihead.sync.client.integration.WailaShellProvider", className);

        Class<?> hudHandler = Class.forName(className);
        Method callbackRegister = hudHandler
            .getMethod(methodName, Class.forName("mcp.mobius.waila.api.IWailaRegistrar"));

        assertTrue("callbackRegister must be static", Modifier.isStatic(callbackRegister.getModifiers()));
        assertEquals(void.class, callbackRegister.getReturnType());
    }

    @Test
    public void appliedEnergisticsPayloadsNameRealTileEntities() throws Exception {
        for (String payload : Arrays.asList(Sync.AE2_DUAL_VERTICAL_PAYLOAD, Sync.AE2_TREADMILL_PAYLOAD)) {
            int lastDot = payload.lastIndexOf('.');
            assertTrue("payload must be a fully qualified class name: " + payload, lastDot > 0);

            String simpleName = payload.substring(lastDot + 1);
            Class<?> tileEntityClass = Class.forName(payload.substring(0, lastDot) + "." + simpleName);

            assertEquals(simpleName, tileEntityClass.getSimpleName());
            assertTrue(payload + " must name a TileEntity", TileEntity.class.isAssignableFrom(tileEntityClass));
        }
    }

    @Test
    public void registerTreadmillEntityAcceptsALivingClass() {
        assertTrue(Sync.registerTreadmillEntity(EntityWolf.class.getName(), 4));
        assertEquals(Integer.valueOf(4), Sync.treadmillEntityHashMap.get(EntityWolf.class));
    }

    @Test
    public void registerTreadmillEntityRejectsNegativePower() {
        assertFalse(Sync.registerTreadmillEntity(EntityChicken.class.getName(), -1));
        assertEquals(savedTreadmillEntities, Sync.treadmillEntityHashMap);
    }

    @Test
    public void registerTreadmillEntityRejectsPlayers() {
        assertFalse(Sync.registerTreadmillEntity(EntityPlayer.class.getName(), 4));
        assertEquals(savedTreadmillEntities, Sync.treadmillEntityHashMap);
    }

    @Test
    public void registerTreadmillEntityRejectsNonLivingClasses() {
        assertFalse(Sync.registerTreadmillEntity(ItemStack.class.getName(), 4));
        assertEquals(savedTreadmillEntities, Sync.treadmillEntityHashMap);
    }

    @Test
    public void registerTreadmillEntityRejectsUnknownClassNames() {
        assertFalse(Sync.registerTreadmillEntity("no.such.Class", 4));
        assertEquals(savedTreadmillEntities, Sync.treadmillEntityHashMap);
    }

    @Test
    public void typedApiRegistersAndResolvesSubclasses() {
        assertTrue(SyncAPI.registerTreadmillEntity(EntityTameable.class, 3));

        assertEquals(Integer.valueOf(3), SyncAPI.powerFor(EntityWolf.class));
        assertEquals(Integer.valueOf(3), SyncAPI.powerFor(EntityOcelot.class));
        assertEquals(Integer.valueOf(3), SyncAPI.powerFor(EntityTameable.class));
        assertTrue(SyncAPI.isRegistered(EntityWolf.class));
        assertFalse(SyncAPI.isRegistered(EntityChicken.class));
        assertNull(SyncAPI.powerFor(EntityChicken.class));

        assertFalse(SyncAPI.registerTreadmillEntity(livingClassOf(EntityPlayer.class), 4));
        assertFalse(SyncAPI.registerTreadmillEntity(EntityWolf.class, -1));
        assertFalse(SyncAPI.registerTreadmillEntity(null, 4));
        assertFalse(Sync.registerTreadmillEntity("no.such.Class", 4));
    }

    @Test
    public void registryViewIsReadOnly() {
        assertThrows(
            UnsupportedOperationException.class,
            () -> SyncAPI.registry()
                .put(EntityPig.class, 99));
    }

    /** Widens a class to the typed parameter so the player-rejection path can be exercised from a test. */
    @SuppressWarnings("unchecked")
    private static Class<? extends EntityLiving> livingClassOf(Class<?> clazz) {
        return (Class<? extends EntityLiving>) clazz;
    }
}
