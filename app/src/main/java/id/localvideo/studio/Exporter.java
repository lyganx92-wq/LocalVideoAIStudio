package id.localvideo.studio;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Menyalin hasil ke galeri HP atau ke folder pilihan pengguna. */
final class Exporter {
    private Exporter() {
    }

    /** @return keterangan tempat file disimpan */
    static String save(Context context, File video, String name, String treeUri) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        if (treeUri != null) {
            Uri tree = Uri.parse(treeUri);
            Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
            Uri doc = DocumentsContract.createDocument(resolver, parent, "video/mp4", name);
            if (doc == null) throw new IOException("Tidak bisa membuat file di folder pilihan");
            copy(resolver, video, doc);
            return "Disimpan di folder pilihan: " + name;
        }
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/LocalVideoAI");
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("Galeri menolak file");
        try {
            copy(resolver, video, uri);
        } catch (IOException e) {
            resolver.delete(uri, null, null);
            throw e;
        }
        values.clear();
        values.put(MediaStore.MediaColumns.IS_PENDING, 0);
        resolver.update(uri, values, null, null);
        return "Disimpan di Galeri: Movies/LocalVideoAI/" + name;
    }

    private static void copy(ContentResolver resolver, File from, Uri to) throws IOException {
        try (InputStream in = new FileInputStream(from); OutputStream out = resolver.openOutputStream(to)) {
            if (out == null) throw new IOException("Tidak bisa menulis file tujuan");
            byte[] buffer = new byte[1 << 16];
            int n;
            while ((n = in.read(buffer)) >= 0) out.write(buffer, 0, n);
        }
    }
}
