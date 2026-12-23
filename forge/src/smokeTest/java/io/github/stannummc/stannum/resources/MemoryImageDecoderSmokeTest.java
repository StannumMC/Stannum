package io.github.stannummc.stannum.resources;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

public final class MemoryImageDecoderSmokeTest {
    public static void main(String[] args) throws Exception {
        BufferedImage image = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 0xE1234567);
        image.setRGB(1, 0, 0x42765432);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);

        var input = new TrackingInput(bytes.toByteArray());
        BufferedImage decoded = MemoryImageDecoder.read(input);
        if (decoded.getRGB(0, 0) != image.getRGB(0, 0) || decoded.getRGB(1, 0) != image.getRGB(1, 0)) {
            throw new AssertionError("Decoded pixel content changed");
        }
        if (input.closed || MemoryImageDecoder.read(new ByteArrayInputStream(new byte[]{1, 2, 3, 4})) != null) {
            throw new AssertionError("Image reader ownership or unknown format behavior changed");
        }
        System.out.println("PASS: in-memory PNG parity, stream ownership and unrecognized input.");
    }

    private static final class TrackingInput extends ByteArrayInputStream {
        boolean closed;

        TrackingInput(byte[] bytes) {
            super(bytes);
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}
