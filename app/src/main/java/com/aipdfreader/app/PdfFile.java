package com.aipdfreader.app;

import android.net.Uri;

public class PdfFile {
    private final Uri uri;
    private final String name;
    private final long size;
    private final long lastModified;
    private final String path;

    public PdfFile(Uri uri, String name, long size, long lastModified, String path) {
        this.uri = uri;
        this.name = name;
        this.size = size;
        this.lastModified = lastModified;
        this.path = path;
    }

    public Uri getUri() {
        return uri;
    }

    public String getName() {
        return name;
    }

    public long getSize() {
        return size;
    }

    public long getLastModified() {
        return lastModified;
    }

    public String getPath() {
        return path;
    }
}
