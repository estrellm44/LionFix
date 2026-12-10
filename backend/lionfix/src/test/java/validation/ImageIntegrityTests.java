package validation;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;

import javax.imageio.ImageIO;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ImageIntegrityTests {

    @ParameterizedTest
    @ValueSource(strings = {"png", "jpeg"})
    void acceptsDecodableImages(String format) throws IOException {
        assertNull(ImageIntegrity.problem(image(format), "image/" + format));
    }

    @ParameterizedTest
    @ValueSource(strings = {"png", "jpeg"})
    void rejectsTruncatedImagesWithValidSignatures(String format) throws IOException {
        byte[] image = image(format);
        byte[] truncated = Arrays.copyOf(image, image.length - 12);
        assertNotNull(ImageIntegrity.problem(truncated, "image/" + format));
    }

    private byte[] image(String format) throws IOException {
        var bytes = new ByteArrayOutputStream();
        var image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        assertTrue(ImageIO.write(image, format, bytes));
        return bytes.toByteArray();
    }
}
