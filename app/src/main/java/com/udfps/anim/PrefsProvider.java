package com.udfps.anim;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;

/**
 * Exposes current animation config to SystemUI so preferences sync on startup
 * even if XSharedPreferences is unavailable.
 */
public class PrefsProvider extends ContentProvider {
    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        if (getContext() == null) return null;
        AnimConfig cfg = AnimConfig.fromPrefs(AnimConfig.openAppPrefs(getContext()));
        MatrixCursor cursor = new MatrixCursor(new String[]{"config_json"});
        cursor.addRow(new Object[]{cfg.toJson()});
        return cursor;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if ("getConfig".equals(method) && getContext() != null) {
            return AnimConfig.fromPrefs(AnimConfig.openAppPrefs(getContext())).toBundle();
        }
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return "vnd.android.cursor.item/vnd.udfps.anim.config";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
