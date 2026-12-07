package validation;

/**
 * Details of the optional photo that arrived with a report.
 *
 * @param contentType the type the upload declared, such as "image/jpeg"
 * @param header      the first bytes of the file, used to confirm it really is
 *                    a JPG or PNG; null skips that check (8 bytes is enough)
 */
public record Photo(String filename, String contentType, long sizeBytes, byte[] header) {

    public Photo {
        filename = filename == null ? "" : filename.trim();
        contentType = contentType == null ? "" : contentType.trim();
    }
}
