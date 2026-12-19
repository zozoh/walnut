package com.site0.walnut.ext.media.imagic.filter;

import java.awt.image.BufferedImage;
import java.io.IOException;

import com.site0.walnut.util.image.Images;
import com.site0.walnut.util.Ws;
import com.site0.walnut.ext.media.imagic.ImagicFilter;

public class CoverImagicFilter implements ImagicFilter {

    @Override
    public BufferedImage doChain(BufferedImage image, String _args) throws NumberFormatException, IOException {
        String[] tmp = Ws.splitIgnoreBlank(_args);
        return Images.clipScale(image, Integer.parseInt(tmp[0]), Integer.parseInt(tmp[1]));
    }

}
