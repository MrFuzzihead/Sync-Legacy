package com.mrfuzzihead.sync.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.junit.Test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mrfuzzihead.sync.common.Sync;

/**
 * Pins the packaged {@code mcmod.info} against the {@code @Mod} annotation. The source file carries
 * <code>${modId}</code>-style tokens that the build replaces, so this is also the only check that
 * {@code processResources} actually ran and produced metadata that FML and the launcher can read.
 */
public class MetadataTest {

    private static final String MC_VERSION = "1.7.10";

    @Test
    public void modInfoHasExactlyOneModEntry() {
        assertEquals("mcmod.info must describe exactly one mod", 1, modList().size());
    }

    @Test
    public void modInfoDeclaresTheLowercaseSyncId() {
        String modId = stringField(modEntry(), "modid");

        assertEquals("sync", modId);
        assertEquals(Sync.MOD_ID, modId);
    }

    @Test
    public void modInfoDeclaresAConcreteVersion() {
        String version = stringField(modEntry(), "version");

        assertFalse(
            "mcmod.info version is empty",
            version.trim()
                .isEmpty());
        assertFalse("mcmod.info version still contains an unexpanded token: " + version, version.contains("${"));
        assertFalse("mcmod.info version is the string 'null'", "null".equals(version));
    }

    @Test
    public void modInfoDeclaresTheMinecraftVersion() {
        assertEquals(MC_VERSION, stringField(modEntry(), "mcversion"));
    }

    @Test
    public void modInfoDescribesTheMod() {
        JsonObject entry = modEntry();

        assertEquals("Sync", stringField(entry, "name"));
        assertTrue("mcmod.info has no 'authorList' field", entry.has("authorList"));
        JsonArray authors = entry.getAsJsonArray("authorList");
        assertTrue("mcmod.info authorList is empty", authors.size() > 0);
    }

    private static String stringField(JsonObject entry, String name) {
        assertTrue("mcmod.info has no '" + name + "' field", entry.has(name));
        return entry.get(name)
            .getAsString();
    }

    private static JsonArray modList() {
        JsonObject root = root();

        assertTrue("mcmod.info has no 'modList' array", root.has("modList"));
        assertTrue(
            "'modList' must be an array",
            root.get("modList")
                .isJsonArray());
        return root.getAsJsonArray("modList");
    }

    private static JsonObject modEntry() {
        JsonArray modList = modList();

        assertTrue("mcmod.info has no mod entry", modList.size() > 0);
        assertTrue(
            "the first modList entry must be an object",
            modList.get(0)
                .isJsonObject());
        return modList.get(0)
            .getAsJsonObject();
    }

    private static JsonObject root() {
        InputStream stream = MetadataTest.class.getResourceAsStream("/mcmod.info");

        assertNotNull(
            "Missing classpath resource /mcmod.info - the test run needs build/resources/main on the classpath",
            stream);
        try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            // Gson 2.2.4: JsonParser is instantiated and only has parse(String|Reader|JsonReader), no static helpers.
            return new JsonParser().parse(reader)
                .getAsJsonObject();
        } catch (IOException e) {
            throw new AssertionError("Failed to read /mcmod.info from the classpath", e);
        }
    }
}
