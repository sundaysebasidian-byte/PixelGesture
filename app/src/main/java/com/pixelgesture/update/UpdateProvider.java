package com.pixelgesture.update;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

public final class UpdateProvider extends ContentProvider {
    private static final String MIME = "application/vnd.android.package-archive";
    private static final String NAME = "Pixel-Gesture.apk";

    @Override public boolean onCreate() { return true; }

    private File checkedFile(Uri uri) {
        String path = uri.getEncodedPath();
        if (path == null || !path.matches("/[1-9][0-9]{0,9}-[0-9a-f]{64}\\.apk")) {
            throw new IllegalArgumentException("Unknown attachment");
        }
        return new File(getContext().getCacheDir(), "verified-updates" + path);
    }

    @Override public String getType(Uri uri) {
        checkedFile(uri);
        return MIME;
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
            String[] selectionArgs, String sortOrder) {
        File file = checkedFile(uri);
        String[] columns = projection == null
                ? new String[] { OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE } : projection;
        MatrixCursor cursor = new MatrixCursor(columns, 1);
        if (file.isFile()) {
            MatrixCursor.RowBuilder row = cursor.newRow();
            for (String column : columns) {
                row.add(OpenableColumns.DISPLAY_NAME.equals(column) ? NAME
                        : OpenableColumns.SIZE.equals(column) ? file.length() : null);
            }
        }
        return cursor;
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Read-only file");
        return ParcelFileDescriptor.open(checkedFile(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection,
            String[] selectionArgs) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}
