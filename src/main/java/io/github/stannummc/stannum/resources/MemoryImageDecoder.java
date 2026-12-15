package io.github.stannummc.stannum.resources;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

public final class MemoryImageDecoder {
    private MemoryImageDecoder() {}

    public static BufferedImage read(InputStream input) throws IOException {
        try (var stream = new DecoderStream(input)) {
            return ImageIO.read(stream);
        }
    }

    private static final class DecoderStream extends MemoryCacheImageInputStream {
        private boolean closed;

        DecoderStream(InputStream input) {
            super(input);
        }

        @Override
        public void close() throws IOException {
            // ImageIO closes the stream when a reader claims it.
            if (!closed) {
                closed = true;
                super.close();
            }
        }
    }
}
