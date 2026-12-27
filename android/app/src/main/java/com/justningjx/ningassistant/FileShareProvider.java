package com.justningjx.ningassistant;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

/**
 * v0.7.25 文件卡打开/分享用的内容提供者（手工打包无 AndroidX，自己实现 FileProvider 等价物）。
 * 只暴露 app 内部 files/files/ 目录下的生成文件，exported=false + 临时授权，
 * 其他 App 只能在主人点开/分享时拿到这一份文件。卓易通同样可用。
 */
public class FileShareProvider extends ContentProvider {
    public static final String AUTHORITY = "com.justningjx.ningassistant.files";

    public static Uri uriFor(File f){
        return new Uri.Builder().scheme("content").authority(AUTHORITY)
            .appendPath(f.getName()).build();
    }

    private File resolve(Uri uri) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if(name == null || name.contains("/") || name.contains(".."))
            throw new FileNotFoundException("bad name");
        File f = new File(new File(getContext().getFilesDir(), "files"), name);
        // v0.7.32 名片分享图存缓存 share/，同样只经临时授权暴露这一份
        if(!f.exists()) f = new File(new File(getContext().getCacheDir(), "share"), name);
        if(!f.exists()) throw new FileNotFoundException(name);
        return f;
    }

    @Override public boolean onCreate(){ return true; }

    @Override public String getType(Uri uri){
        try{ return FileMaker.mimeOf(resolve(uri).getName()); }
        catch(Exception e){ return "application/octet-stream"; }
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder){
        MatrixCursor c = new MatrixCursor(new String[]{
            OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        try{
            File f = resolve(uri);
            c.addRow(new Object[]{f.getName(), f.length()});
        }catch(Exception ignored){}
        return c;
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode)
            throws FileNotFoundException {
        return ParcelFileDescriptor.open(resolve(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Uri insert(Uri uri, ContentValues values){
        throw new UnsupportedOperationException();
    }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs){
        throw new UnsupportedOperationException();
    }
    @Override public int update(Uri uri, ContentValues values, String selection,
                                String[] selectionArgs){
        throw new UnsupportedOperationException();
    }
}
