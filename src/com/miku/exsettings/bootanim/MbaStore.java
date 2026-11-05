/*
 * Copyright (C) 2026 Miku UI
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.miku.exsettings.bootanim;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.system.ErrnoException;
import android.system.Os;
import android.text.TextUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Imported packs live only under {@link #DIR}. The built-in pair stays in
 * {@code /product/media} and is one logical "default" entry.
 */
public final class MbaStore {

    public static final String DEFAULT_ID = "default";
    public static final int OK = 0;
    public static final int ERR_TYPE = 1;
    public static final int ERR_IO = 2;

    static final String DIR = "/data/misc/bootanim/custom";
    private static final String SELECTED = DIR + "/selected";
    private static final String LIGHT = "/product/media/bootanimation.mba";
    private static final String DARK = "/product/media/bootanimation-dark.mba";
    private static final long MAX_BYTES = 64L * 1024L * 1024L;

    public static final class Pack {
        public final String id;
        public final String title;
        public final String path;
        public final boolean builtin;

        Pack(String id, String title, String path, boolean builtin) {
            this.id = id;
            this.title = title;
            this.path = path;
            this.builtin = builtin;
        }
    }

    public static final class ImportResult {
        public final int error;
        public final String id;

        private ImportResult(int error, String id) {
            this.error = error;
            this.id = id;
        }
    }

    private MbaStore() {}

    public static List<Pack> list(String defaultTitle, boolean night) {
        List<Pack> packs = new ArrayList<>();
        packs.add(new Pack(DEFAULT_ID, defaultTitle, pathFor(DEFAULT_ID, night), true));
        File dir = new File(DIR);
        File[] files = dir.listFiles();
        if (files == null) {
            return packs;
        }
        Arrays.sort(files, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        for (File file : files) {
            String name = file.getName();
            if (!file.isFile() || !name.toLowerCase(Locale.US).endsWith(".mba")) {
                continue;
            }
            packs.add(new Pack(name, titleOf(name), file.getAbsolutePath(), false));
        }
        return packs;
    }

    public static String selectedId() {
        String name = readSmall(SELECTED);
        if (TextUtils.isEmpty(name) || DEFAULT_ID.equals(name)) {
            return DEFAULT_ID;
        }
        if (!isSafeFileName(name) || !new File(DIR, name).isFile()) {
            return DEFAULT_ID;
        }
        return name;
    }

    public static String pathFor(String id, boolean night) {
        if (id == null || DEFAULT_ID.equals(id)) {
            String preferred = night ? DARK : LIGHT;
            if (new File(preferred).isFile()) {
                return preferred;
            }
            return new File(LIGHT).isFile() ? LIGHT : DARK;
        }
        return new File(DIR, id).getAbsolutePath();
    }

    public static boolean select(String id) {
        if (!DEFAULT_ID.equals(id)) {
            if (!isSafeFileName(id) || !new File(DIR, id).isFile()) {
                return false;
            }
        }
        return writeSmall(SELECTED, id);
    }

    public static ImportResult importPack(Context context, Uri uri) {
        String display = queryDisplayName(context, uri);
        if (display == null || !display.toLowerCase(Locale.US).endsWith(".mba")) {
            return new ImportResult(ERR_TYPE, null);
        }
        String safe = sanitize(display);
        if (safe == null) {
            return new ImportResult(ERR_TYPE, null);
        }
        File dir = ensureDir();
        if (dir == null) {
            return new ImportResult(ERR_IO, null);
        }
        File tmp = new File(dir, ".import.tmp");
        tmp.delete();
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                return new ImportResult(ERR_IO, null);
            }
            try (OutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[8192];
                long total = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_BYTES) {
                        tmp.delete();
                        return new ImportResult(ERR_IO, null);
                    }
                    out.write(buf, 0, n);
                }
            }
        } catch (IOException e) {
            tmp.delete();
            return new ImportResult(ERR_IO, null);
        }
        if (!chmod(tmp, 0644)) {
            tmp.delete();
            return new ImportResult(ERR_IO, null);
        }
        if (!MbaPreview.isPack(tmp)) {
            tmp.delete();
            return new ImportResult(ERR_TYPE, null);
        }
        File dest = uniqueDest(dir, safe);
        if (!tmp.renameTo(dest) || !chmod(dest, 0644)) {
            tmp.delete();
            dest.delete();
            return new ImportResult(ERR_IO, null);
        }
        return new ImportResult(OK, dest.getName());
    }

    static String titleOf(String filename) {
        String lower = filename.toLowerCase(Locale.US);
        if (lower.endsWith(".mba")) {
            return filename.substring(0, filename.length() - 4);
        }
        return filename;
    }

    private static File uniqueDest(File dir, String name) {
        File dest = new File(dir, name);
        if (!dest.exists()) {
            return dest;
        }
        String stem = name.substring(0, name.length() - 4);
        for (int i = 2; i < 1000; i++) {
            File candidate = new File(dir, stem + "-" + i + ".mba");
            if (!candidate.exists()) {
                return candidate;
            }
        }
        return new File(dir, stem + "-" + System.currentTimeMillis() + ".mba");
    }

    private static String sanitize(String name) {
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = name.replace("\r", "").replace("\n", "").replace("\t", "").trim();
        if (name.toLowerCase(Locale.US).endsWith(".mba")) {
            name = name.substring(0, name.length() - 4) + ".mba";
        }
        if (!isSafeFileName(name)) {
            return null;
        }
        if (name.length() > 80) {
            name = name.substring(0, 76) + ".mba";
        }
        return name;
    }

    private static boolean isSafeFileName(String name) {
        if (TextUtils.isEmpty(name) || name.charAt(0) == '.' || name.contains("..")) {
            return false;
        }
        if (name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) {
            return false;
        }
        return name.toLowerCase(Locale.US).endsWith(".mba");
    }

    private static File ensureDir() {
        File dir = new File(DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            return null;
        }
        if (!chmod(dir, 0755)) {
            return null;
        }
        return dir;
    }

    private static boolean chmod(File file, int mode) {
        try {
            Os.chmod(file.getAbsolutePath(), mode);
            return true;
        } catch (ErrnoException e) {
            return false;
        }
    }

    private static String readSmall(String path) {
        try (InputStream in = new java.io.FileInputStream(path)) {
            byte[] buf = in.readNBytes(256);
            String text = new String(buf, StandardCharsets.UTF_8).trim();
            int nl = text.indexOf('\n');
            if (nl >= 0) {
                text = text.substring(0, nl).trim();
            }
            return text;
        } catch (IOException e) {
            return "";
        }
    }

    private static boolean writeSmall(String path, String value) {
        File dir = ensureDir();
        if (dir == null) {
            return false;
        }
        File tmp = new File(dir, ".selected.tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write((value + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            tmp.delete();
            return false;
        }
        if (!chmod(tmp, 0644)) {
            tmp.delete();
            return false;
        }
        File dest = new File(path);
        if (!tmp.renameTo(dest)) {
            tmp.delete();
            return false;
        }
        if (!chmod(dest, 0644)) {
            dest.delete();
            return false;
        }
        return true;
    }

    private static String queryDisplayName(Context context, Uri uri) {
        try (Cursor cursor = context.getContentResolver().query(
                uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                return cursor.getString(0);
            }
        } catch (SecurityException ignored) {
        }
        String last = uri.getLastPathSegment();
        return last == null ? null : last;
    }
}
