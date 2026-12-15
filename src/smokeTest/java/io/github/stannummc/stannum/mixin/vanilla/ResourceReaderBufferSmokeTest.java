package io.github.stannummc.stannum.mixin.vanilla;

import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public final class ResourceReaderBufferSmokeTest {
    public static void main(String[] args) throws Exception {
        byte[] text = ("元素🌿".repeat(2500) + "\r\n末行").getBytes(StandardCharsets.UTF_8);
        class TrackingInput extends ByteArrayInputStream {
            boolean closed;

            TrackingInput() {
                super(text);
            }

            @Override
            public void close() {
                closed = true;
            }
        }
        var input = new TrackingInput();
        var mixin = new ResourceReaderBufferMixin() {};
        try (var reader = mixin.stannum$useSmallerTextBuffer(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            reader.mark(12000);
            String first = reader.readLine();
            check(first.equals("元素🌿".repeat(2500)), "Long UTF-8 line with surrogate pairs changed");
            reader.reset();
            check(first.equals(reader.readLine()), "Reader mark crossing the small buffer was lost");
            check("末行".equals(reader.readLine()) && reader.readLine() == null, "Final line or EOF changed");
        }
        check(input.closed, "Resource stream must close through the buffered reader");
        System.out.println("PASS: smaller resource buffer retains decoding, line endings, mark/reset, EOF and close");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
