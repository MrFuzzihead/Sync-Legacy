package com.mrfuzzihead.sync.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Enforces the reflection/ASM policy recorded in {@code docs/CODEBASE-AUDIT.md}: runtime bytecode access belongs in the
 * mixin package, never in ordinary production code.
 * <p>
 * This is a source-level guard rather than a classpath scan: the point is to stop a reviewer from re-introducing a
 * private-field reflection helper, a coremod transformer or an access-transformer file without the mixin
 * infrastructure noticing. {@code Class.forName} is deliberately allowed — the IMC treadmill API resolves a class
 * name by contract, not to bypass encapsulation.
 * </p>
 */
public class ReflectionPolicyTest {

    private static final List<String> FORBIDDEN_TOKENS = Arrays.asList(
        "ObfuscationReflectionHelper",
        "java.lang.reflect",
        "setAccessible(",
        "getDeclaredField(",
        "getDeclaredMethod(",
        "getDeclaredConstructor(",
        "org.objectweb.asm",
        "ClassReader",
        "ClassWriter",
        "IClassTransformer",
        "IFMLLoadingPlugin",
        "getAccessTransformerClass");

    @Test
    public void productionSourcesUseNoReflectionOrAsm() throws IOException {
        Path sourceRoot = Paths.get("src/main/java");
        assertTrue("production source root must exist: " + sourceRoot.toAbsolutePath(), Files.isDirectory(sourceRoot));

        List<String> violations = new ArrayList<>();
        List<Path> sources = new ArrayList<>();
        try (java.util.stream.Stream<Path> stream = Files.walk(sourceRoot)) {
            stream.filter(
                path -> path.toString()
                    .endsWith(".java"))
                .forEach(sources::add);
        }
        assertTrue("no production sources found under " + sourceRoot.toAbsolutePath(), !sources.isEmpty());

        for (Path source : sources) {
            String text = new String(Files.readAllBytes(source), StandardCharsets.UTF_8);
            for (String token : FORBIDDEN_TOKENS) {
                if (text.contains(token)) {
                    violations.add(source + " contains " + token);
                }
            }
        }

        assertTrue("runtime access must go through a mixin, not reflection/ASM: " + violations, violations.isEmpty());
    }

    @Test
    public void mixinConfigIsPackagedAndListsTheClientAccessor() {
        InputStream stream = ReflectionPolicyTest.class.getResourceAsStream("/mixins.sync.json");
        assertNotNull("mixins.sync.json must be on the classpath (processed resources)", stream);

        JsonObject config;
        try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            config = new JsonParser().parse(reader)
                .getAsJsonObject();
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read mixins.sync.json", e);
        }

        assertEquals(
            "com.mrfuzzihead.sync.mixins",
            config.get("package")
                .getAsString());
        assertEquals(
            "mixins.sync.refmap.json",
            config.get("refmap")
                .getAsString());
        assertEquals(
            "JAVA_8",
            config.get("compatibilityLevel")
                .getAsString());
        assertTrue(
            config.get("required")
                .getAsBoolean());

        JsonArray client = config.getAsJsonArray("client");
        assertNotNull("the accessor mixin must be registered as a client mixin", client);
        boolean registered = false;
        for (int i = 0; i < client.size(); i++) {
            if ("ThreadDownloadImageDataAccessor".equals(
                client.get(i)
                    .getAsString())) {
                registered = true;
            }
        }
        assertTrue("ThreadDownloadImageDataAccessor must be listed under client", registered);
    }

    @Test
    public void theAccessorMixinTargetsTheDownloadedImage() throws IOException {
        Path mixin = Paths.get("src/main/java/com/mrfuzzihead/sync/mixins/ThreadDownloadImageDataAccessor.java");
        assertTrue("the accessor mixin must exist: " + mixin.toAbsolutePath(), Files.isRegularFile(mixin));

        String source = new String(Files.readAllBytes(mixin), StandardCharsets.UTF_8);
        assertTrue(source.contains("@Mixin(ThreadDownloadImageData.class)"));
        assertTrue(source.contains("@Accessor(\"bufferedImage\")"));
    }
}
