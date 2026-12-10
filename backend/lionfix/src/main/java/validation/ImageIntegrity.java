package validation;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.zip.CRC32;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

/** Verify that an upload can be decoded before writing it to disk. */
public final class ImageIntegrity {

    private static final long MAX_PIXELS = 32_000_000;
    private static final int PNG_END = 0x49454E44;

    private ImageIntegrity() {
    }

    public static String problem(byte[] bytes, String contentType) {
        if ("image/png".equalsIgnoreCase(contentType) && !hasValidPngChunks(bytes)) {
            return "The photo is damaged. Choose another JPG or PNG.";
        }

        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (readers.hasNext()) {
                var reader = readers.next();
                try {
                    reader.setInput(input, true, true);
                    if ((long) reader.getWidth(0) * reader.getHeight(0) > MAX_PIXELS) {
                        return "Choose a photo with no more than 32 megapixels.";
                    }
                    boolean[] warned = {false};
                    reader.addIIOReadWarningListener((source, warning) -> warned[0] = true);
                    if (reader.read(0) != null && !warned[0]) {
                        return null;
                    }
                } finally {
                    reader.dispose();
                }
            }
        } catch (IOException | IllegalArgumentException exception) {
            // A readable header alone does not make the image usable.
        }
        return "The photo is damaged. Choose another JPG or PNG.";
    }

    private static boolean hasValidPngChunks(byte[] bytes) {
        if (bytes.length < 20) {
            return false;
        }
        var buffer = ByteBuffer.wrap(bytes);
        buffer.position(8);
        var crc = new CRC32();
        while (buffer.remaining() >= 12) {
            int length = buffer.getInt();
            if (length < 0 || length > buffer.remaining() - 8) {
                return false;
            }
            int offset = buffer.position();
            int type = buffer.getInt();
            buffer.position(buffer.position() + length);
            crc.reset();
            crc.update(bytes, offset, Integer.BYTES + length);
            if ((int) crc.getValue() != buffer.getInt()) {
                return false;
            }
            if (type == PNG_END) {
                return length == 0 && !buffer.hasRemaining();
            }
        }
        return false;
    }
}
