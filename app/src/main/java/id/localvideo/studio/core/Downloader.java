package id.localvideo.studio.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** Unduhan yang bisa dilanjutkan, diverifikasi ukuran dan SHA-256. */
public final class Downloader {

    public interface Listener {
        /** @param total -1 bila server tidak memberi tahu ukuran */
        void onProgress(String phase, long done, long total);
    }

    public static final class Cancelled extends IOException {
        public Cancelled() {
            super("Dibatalkan");
        }
    }

    private Downloader() {
    }

    public static void download(String url, File dest, long expectedSize, String sha256,
                                Listener listener, AtomicBoolean cancel) throws IOException {
        File part = new File(dest.getPath() + ".part");
        long have = part.exists() ? part.length() : 0;
        if (expectedSize > 0 && have > expectedSize) {
            delete(part);
            have = 0;
        }
        if (expectedSize <= 0 || have < expectedSize) {
            fetch(url, part, have, expectedSize, listener, cancel);
        }
        if (expectedSize > 0 && part.length() != expectedSize) {
            throw new IOException("Unduhan belum lengkap (" + part.length() + " dari " + expectedSize
                    + " byte). Tekan unduh lagi untuk melanjutkan.");
        }
        if (sha256 != null && !sha256.isEmpty()) {
            String actual = sha256Of(part, listener, cancel);
            if (!actual.equalsIgnoreCase(sha256)) {
                delete(part);
                throw new IOException("Verifikasi SHA-256 gagal; file rusak sudah dihapus. Unduh ulang.");
            }
        }
        if (dest.exists()) delete(dest);
        if (!part.renameTo(dest)) throw new IOException("Tidak bisa memindahkan file ke " + dest);
    }

    private static void fetch(String start, File part, long have, long expectedSize,
                              Listener listener, AtomicBoolean cancel) throws IOException {
        URL url = new URL(start);
        boolean secure = "https".equalsIgnoreCase(url.getProtocol());
        HttpURLConnection c = null;
        int code = 0;
        for (int hop = 0; hop < 8; hop++) {
            c = (HttpURLConnection) url.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(30_000);
            c.setReadTimeout(60_000);
            c.setRequestProperty("User-Agent", "LocalVideoAIStudio/1.0");
            c.setRequestProperty("Accept-Encoding", "identity");
            if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
            code = c.getResponseCode();
            if (code != 301 && code != 302 && code != 303 && code != 307 && code != 308) break;
            String location = c.getHeaderField("Location");
            c.disconnect();
            c = null;
            if (location == null) throw new IOException("Pengalihan tanpa alamat tujuan");
            url = new URL(url, location);
            if (secure && !"https".equalsIgnoreCase(url.getProtocol())) {
                throw new IOException("Server mengalihkan ke koneksi tidak aman; dibatalkan.");
            }
        }
        if (c == null) throw new IOException("Terlalu banyak pengalihan");
        try {
            boolean append;
            if (code == 206) {
                append = true;
            } else if (code == 200) {
                append = false;
                have = 0;
            } else if (code == 416) {
                delete(part);
                throw new IOException("Sisa unduhan lama tidak cocok dan sudah dihapus. Unduh ulang.");
            } else {
                throw new IOException("Server menjawab HTTP " + code);
            }
            long length = contentLength(c);
            long total = expectedSize > 0 ? expectedSize : (length >= 0 ? have + length : -1);
            long done = have;
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part, append)) {
                byte[] buffer = new byte[1 << 16];
                long lastReport = 0;
                int n;
                while ((n = in.read(buffer)) >= 0) {
                    if (cancel.get()) throw new Cancelled();
                    out.write(buffer, 0, n);
                    done += n;
                    if (expectedSize > 0 && done > expectedSize) {
                        throw new IOException("Server mengirim lebih banyak data dari yang seharusnya");
                    }
                    if (done - lastReport >= (1 << 20)) {
                        lastReport = done;
                        listener.onProgress("mengunduh", done, total);
                    }
                }
                listener.onProgress("mengunduh", done, total);
            }
        } finally {
            c.disconnect();
        }
    }

    private static long contentLength(HttpURLConnection c) {
        try {
            String value = c.getHeaderField("Content-Length");
            return value == null ? -1 : Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static String sha256Of(File file, Listener listener, AtomicBoolean cancel) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        long total = file.length();
        long done = 0;
        long lastReport = 0;
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[1 << 16];
            int n;
            while ((n = in.read(buffer)) >= 0) {
                if (cancel.get()) throw new Cancelled();
                digest.update(buffer, 0, n);
                done += n;
                if (done - lastReport >= (8 << 20)) {
                    lastReport = done;
                    listener.onProgress("memverifikasi", done, total);
                }
            }
        }
        StringBuilder hex = new StringBuilder(64);
        for (byte b : digest.digest()) hex.append(String.format(Locale.ROOT, "%02x", b & 0xFF));
        return hex.toString();
    }

    private static void delete(File f) throws IOException {
        if (f.exists() && !f.delete()) throw new IOException("Tidak bisa menghapus " + f);
    }
}
