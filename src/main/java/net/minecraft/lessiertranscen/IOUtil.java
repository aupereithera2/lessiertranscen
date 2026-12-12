package net.minecraft.lessiertranscen;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;

public final class IOUtil {

    private static final InputStream getInputStream(byte[] data) {
        return new ByteArrayInputStream(data);
    }

    public static final byte[] getByteArray(InputStream in) throws IOException {
        try (InputStream is = in) {
            return is.readAllBytes();
        }
    }

    private static final byte[] readURL(URL url) throws IOException {
        try (InputStream is = url.openStream()) {
            return getByteArray(is);
        }
    }
}
