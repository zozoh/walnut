package com.site0.walnut.util.image;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Base64;

import org.junit.Test;

import net.coobird.thumbnailator.Thumbnails;

public class ImagesWebpTest {

    // 16x8 RGB WebP (lossy), generated once with Pillow
    private static final String TINY_WEBP = "UklGRjgAAABXRUJQVlA4ICwAAACQAQCdASoQAAgAAUAmJaACdLoAA5gA/vAb38Qu9kOf/37S/8Cd/8Cd/0MAAA==";

    @Test
    public void read_and_thumbnail() throws Exception {
        byte[] data = Base64.getDecoder().decode(TINY_WEBP);

        BufferedImage im = Images.read(new ByteArrayInputStream(data));
        assertNotNull("ImageIO must provide a WebP reader", im);
        assertEquals(16, im.getWidth());
        assertEquals(8, im.getHeight());

        BufferedImage thumb = Thumbnails.of(im).size(8, 8).outputFormat("JPEG").asBufferedImage();
        assertEquals(8, thumb.getWidth());
        assertEquals(4, thumb.getHeight());
    }
}
