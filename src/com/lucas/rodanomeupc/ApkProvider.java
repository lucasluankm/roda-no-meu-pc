package com.lucas.rodanomeupc;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/**
 * Expõe somente o APK baixado em cache/updates para o instalador do Android.
 * Não é um provedor genérico de arquivos: qualquer caminho fora dessa pasta
 * é recusado depois da canonicalização.
 */
public class ApkProvider extends ContentProvider {
    static final String AUTHORITY = "com.lucas.rodanomeupc.fileprovider";
    static final String APK_MIME = "application/vnd.android.package-archive";

    private File resolve(Uri uri) throws IOException {
        File base = new File(getContext().getCacheDir(), "updates").getCanonicalFile();
        String name = uri.getLastPathSegment();
        if (name == null || name.contains("/") || name.contains("\\")) {
            throw new FileNotFoundException("Arquivo inválido");
        }
        File file = new File(base, name).getCanonicalFile();
        if (!file.getPath().startsWith(base.getPath() + File.separator)) {
            throw new FileNotFoundException("Arquivo fora da pasta permitida");
        }
        return file;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        try {
            File file = resolve(uri);
            MatrixCursor cursor = new MatrixCursor(
                    new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            if (file.isFile()) {
                cursor.addRow(new Object[]{file.getName(), file.length()});
            }
            return cursor;
        } catch (IOException e) {
            return new MatrixCursor(
                    new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        }
    }

    @Override
    public String getType(Uri uri) {
        return APK_MIME;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Somente leitura");
        try {
            File file = resolve(uri);
            if (!file.isFile()) throw new FileNotFoundException("APK não encontrado");
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (IOException e) {
            FileNotFoundException wrapped = new FileNotFoundException(e.getMessage());
            wrapped.initCause(e);
            throw wrapped;
        }
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}
