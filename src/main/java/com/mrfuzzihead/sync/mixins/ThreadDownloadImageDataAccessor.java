package com.mrfuzzihead.sync.mixins;

import java.awt.image.BufferedImage;

import net.minecraft.client.renderer.ThreadDownloadImageData;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Accessor mixin for the private {@code bufferedImage} field of {@link ThreadDownloadImageData}.
 * <p>
 * The shell destruction renderer re-stitches a downloaded player skin into the six cuboid faces, which needs the raw
 * image the download thread produced. 1.7.10 exposes a setter but no getter, so this accessor replaces the
 * private-field reflection call that used to read it.
 * </p>
 * <p>
 * The mixin is client-only: the target class does not exist on a dedicated server, and the registration lives under
 * {@code "client"} in {@code mixins.sync.json}. The refmap maps the MCP field name to the production name.
 * </p>
 */
@Mixin(ThreadDownloadImageData.class)
public interface ThreadDownloadImageDataAccessor {

    @Accessor("bufferedImage")
    BufferedImage getBufferedImage();
}
