package com.sidedroid.core;

import android.util.Base64;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Pairing-file import/export, mirroring the iOS deep link sidedroid://pairingFile?data=… */
public final class PairingFileStore {
    private PairingFileStore() {}

    public static String path() {
        return new File(Core.context().getFilesDir(), "pairing/DevicePairing.plist").getAbsolutePath();
    }

    /** Accepts base64 plist data (or raw XML). Returns the saved path, or null. */
    public static String saveBase64(String text) {
        byte[] bytes = decodeLenient(text);
        if (bytes == null) return null;
        String head = new String(bytes, 0, Math.min(bytes.length, 64), StandardCharsets.UTF_8);
        if (!head.contains("plist") && !head.contains("<dict")) return null;

        File f = new File(path());
        File parent = f.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) return null;
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(bytes);
        } catch (IOException e) {
            LogStore.append("[pairing] write failed: " + e);
            return null;
        }
        return f.getAbsolutePath();
    }

    private static byte[] decodeLenient(String text) {
        String trimmed = text.trim();
        if (trimmed.startsWith("<")) return trimmed.getBytes(StandardCharsets.UTF_8);
        try {
            return Base64.decode(trimmed, Base64.DEFAULT);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
