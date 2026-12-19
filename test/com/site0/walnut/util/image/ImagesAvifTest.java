package com.site0.walnut.util.image;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Base64;

import org.junit.Test;

import net.coobird.thumbnailator.Thumbnails;

public class ImagesAvifTest {

    // 16x8 AVIF still image, generated once with ffmpeg (libaom-av1)
    private static final String TINY_AVIF = "AAAAIGZ0eXBhdmlmAAAAAGF2aWZtaWYxbWlhZk1BMUIAAAD5bWV0YQAAAAAAAAAvaGRscgAAAAAAAAAAcGljdAAAAAAAAAAAAAAAAFBpY3R1cmVIYW5kbGVyAAAAAA5waXRtAAAAAAABAAAAHmlsb2MAAAAARAAAAQABAAAAAQAAASEAAAAaAAAAKGlpbmYAAAAAAAEAAAAaaW5mZQIAAAAAAQAAYXYwMUNvbG9yAAAAAGppcHJwAAAAS2lwY28AAAAUaXNwZQAAAAAAAAAQAAAACAAAABBwaXhpAAAAAAMICAgAAAAMYXYxQ4EADAAAAAATY29scm5jbHgAAgACAAIAAAAAF2lwbWEAAAAAAAAAAQABBAECgwQAAAAibWRhdAoFGAy/tgEyERoAAABQAAAAAMNe+JRMNOkE";

    @Test
    public void read_and_thumbnail() throws Exception {
        byte[] data = Base64.getDecoder().decode(TINY_AVIF);

        BufferedImage im = Images.read(new ByteArrayInputStream(data));
        assertNotNull("ImageIO must provide an AVIF reader", im);
        assertEquals(16, im.getWidth());
        assertEquals(8, im.getHeight());

        BufferedImage thumb = Thumbnails.of(im).size(8, 8).outputFormat("JPEG").asBufferedImage();
        assertEquals(8, thumb.getWidth());
        assertEquals(4, thumb.getHeight());
    }
}
