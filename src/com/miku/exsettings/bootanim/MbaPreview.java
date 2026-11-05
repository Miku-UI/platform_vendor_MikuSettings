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

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Thumbnails plus the bitmaps the preview loops like the boot animation. */
public final class MbaPreview {

    public static final class Clip {
        public final int background;
        public final int sceneW;
        public final int sceneH;
        public final int rows;
        public final int gapX;
        public final int gapY;
        public final int fps;
        public final float speed;
        public final Bitmap tile;
        public final Bitmap foreground;
        public final boolean fgOn;
        public final float fgX;
        public final float fgY;
        public final float fgScale;
        public final int fgOrigW;
        public final int fgOrigH;

        Clip(int background, int sceneW, int sceneH, int rows, int gapX, int gapY, int fps,
                float speed, Bitmap tile, Bitmap foreground, boolean fgOn, float fgX, float fgY,
                float fgScale, int fgOrigW, int fgOrigH) {
            this.background = background;
            this.sceneW = sceneW;
            this.sceneH = sceneH;
            this.rows = rows;
            this.gapX = gapX;
            this.gapY = gapY;
            this.fps = fps;
            this.speed = speed;
            this.tile = tile;
            this.foreground = foreground;
            this.fgOn = fgOn;
            this.fgX = fgX;
            this.fgY = fgY;
            this.fgScale = fgScale;
            this.fgOrigW = fgOrigW;
            this.fgOrigH = fgOrigH;
        }
    }

    public static final class Frames {
        public final int background;
        public final Bitmap thumb;
        public final Clip clip;

        Frames(int background, Bitmap thumb, Clip clip) {
            this.background = background;
            this.thumb = thumb;
            this.clip = clip;
        }
    }

    private static final class Scene {
        int width = 1080;
        int height = 2160;
        int fps = 30;
        int bg = 0xFFF4F4F4;
        boolean dark;
        int rows = 1;
        int gapX;
        int gapY;
        float speed = 140f;
        boolean fgOn;
        float fgX;
        float fgY;
        float fgScale = 1f;
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "miku-bootanim");
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });
    private static final LruCache<String, Frames> CACHE = new LruCache<>(6);

    private MbaPreview() {}

    public static boolean isPack(File file) {
        return readScene(file) != null;
    }

    public static void run(Runnable work) {
        EXEC.execute(work);
    }

    public static void load(String path, Consumer<Frames> onMain) {
        EXEC.execute(() -> {
            Frames frames;
            try {
                frames = loadCached(path);
            } catch (Throwable throwable) {
                frames = solid(0xFFF4F4F4);
            }
            Frames published = frames;
            MAIN.post(() -> onMain.accept(published));
        });
    }

    private static Frames loadCached(String path) {
        File file = new File(path);
        String key = path + ":" + file.lastModified() + ":" + file.length();
        synchronized (CACHE) {
            Frames cached = CACHE.get(key);
            if (cached != null) {
                return cached;
            }
        }
        Frames fresh = decode(file);
        synchronized (CACHE) {
            CACHE.put(key, fresh);
        }
        return fresh;
    }

    private static Frames decode(File file) {
        Scene scene = readScene(file);
        if (scene == null) {
            return solid(0xFFF4F4F4);
        }
        Bitmap tile = null;
        Bitmap foreground = null;
        int fgOrigW = 0;
        int fgOrigH = 0;
        ZipFile zip = null;
        try {
            zip = new ZipFile(file);
            tile = decodeEntry(zip, "tile.png", 1024);
            int[] bounds = entryBounds(zip, "foreground.png");
            fgOrigW = bounds[0];
            fgOrigH = bounds[1];
            int maxEdge = 1280;
            if (fgOrigW > 0 && fgOrigH > 0) {
                foreground = decodeEntry(zip, "foreground.png", maxEdge);
            }
        } catch (IOException ignored) {
            return solid(scene.bg);
        } finally {
            close(zip);
        }
        Bitmap thumb = drawThumb(scene, foreground);
        if (scene.dark && tile != null) {
            tile = tintBlack(tile);
        }
        Clip clip = new Clip(scene.bg, scene.width, scene.height, scene.rows, scene.gapX,
                scene.gapY, scene.fps, scene.speed, tile, foreground, scene.fgOn, scene.fgX,
                scene.fgY, scene.fgScale, fgOrigW, fgOrigH);
        return new Frames(scene.bg, thumb, clip);
    }

    private static Frames solid(int color) {
        Bitmap thumb = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
        new Canvas(thumb).drawColor(color);
        Clip clip = new Clip(color, 1080, 2160, 1, 0, 0, 30, 140f, null, null, false, 0f, 0f,
                1f, 0, 0);
        return new Frames(color, thumb, clip);
    }

    private static Bitmap tintBlack(Bitmap source) {
        Bitmap tinted = Bitmap.createBitmap(source.getWidth(), source.getHeight(),
                Bitmap.Config.ARGB_8888);
        new Canvas(tinted).drawBitmap(source, 0f, 0f, darkTilePaint());
        source.recycle();
        return tinted;
    }

    private static Bitmap drawThumb(Scene scene, Bitmap foreground) {
        final int size = 320;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(scene.bg);
        if (foreground == null) {
            return bitmap;
        }
        float scale = Math.min(size / (float) foreground.getWidth(),
                size / (float) foreground.getHeight());
        float dw = foreground.getWidth() * scale;
        float dh = foreground.getHeight() * scale;
        float x = (size - dw) / 2f;
        float y = (size - dh) / 2f;
        canvas.drawBitmap(foreground, null, new RectF(x, y, x + dw, y + dh), bitmapPaint());
        return bitmap;
    }

    private static Paint bitmapPaint() {
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        return paint;
    }

    private static Paint darkTilePaint() {
        Paint paint = bitmapPaint();
        // flags dark=1 tints tile RGB to black and keeps alpha.
        paint.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[] {
                0, 0, 0, 0, 0,
                0, 0, 0, 0, 0,
                0, 0, 0, 0, 0,
                0, 0, 0, 1, 0,
        })));
        return paint;
    }

    private static Scene readScene(File file) {
        if (file == null || !file.isFile()) {
            return null;
        }
        ZipFile zip = null;
        try {
            zip = new ZipFile(file);
            ZipEntry entry = zip.getEntry("mba.txt");
            if (entry == null) {
                return null;
            }
            Scene scene = new Scene();
            boolean sawTag = false;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    zip.getInputStream(entry), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty() || line.charAt(0) == '#') {
                        continue;
                    }
                    int space = line.indexOf(' ');
                    String tag = space < 0 ? line : line.substring(0, space);
                    String rest = space < 0 ? "" : line.substring(space + 1).trim();
                    switch (tag) {
                        case "mba":
                            sawTag = true;
                            break;
                        case "size":
                            sawTag = true;
                            String[] size = rest.split("\\s+");
                            if (size.length >= 2) {
                                scene.width = clamp(parseInt(size[0], scene.width), 160, 3840);
                                scene.height = clamp(parseInt(size[1], scene.height), 160, 3840);
                            }
                            if (size.length >= 3) {
                                scene.fps = clamp(parseInt(size[2], scene.fps), 1, 120);
                            }
                            break;
                        case "bg":
                            scene.bg = parseBg(rest);
                            break;
                        case "flags":
                            String[] flags = rest.split("\\s+");
                            scene.dark = flags.length > 0 && parseInt(flags[0], 0) == 1;
                            break;
                        case "loop":
                            String[] loop = rest.split("\\s+");
                            if (loop.length >= 3) {
                                scene.rows = clamp(parseInt(loop[0], 1), 1, 24);
                                scene.gapX = Math.max(0, parseInt(loop[1], 0));
                                scene.gapY = Math.max(0, parseInt(loop[2], 0));
                            }
                            if (loop.length >= 4) {
                                scene.speed = parseFloat(loop[3], scene.speed);
                            }
                            break;
                        case "fg":
                            String[] fg = rest.split("\\s+");
                            if (fg.length >= 1) {
                                scene.fgOn = parseInt(fg[0], 0) == 1;
                            }
                            if (fg.length >= 4) {
                                scene.fgX = parseFloat(fg[1], 0f);
                                scene.fgY = parseFloat(fg[2], 0f);
                                scene.fgScale = parseFloat(fg[3], 1f);
                                if (scene.fgScale <= 0f) {
                                    scene.fgScale = 1f;
                                }
                            }
                            break;
                        default:
                            break;
                    }
                }
            }
            return sawTag ? scene : null;
        } catch (IOException e) {
            return null;
        } finally {
            close(zip);
        }
    }

    private static int[] entryBounds(ZipFile zip, String name) {
        int[] bounds = new int[] {0, 0};
        ZipEntry entry = zip.getEntry(name);
        if (entry == null) {
            return bounds;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream in = zip.getInputStream(entry)) {
            BitmapFactory.decodeStream(in, null, options);
        } catch (IOException ignored) {
            return bounds;
        }
        bounds[0] = Math.max(0, options.outWidth);
        bounds[1] = Math.max(0, options.outHeight);
        return bounds;
    }

    private static Bitmap decodeEntry(ZipFile zip, String name, int maxEdge) {
        ZipEntry entry = zip.getEntry(name);
        if (entry == null) {
            return null;
        }
        int[] bounds = entryBounds(zip, name);
        if (bounds[0] <= 0 || bounds[1] <= 0) {
            return null;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        options.inSampleSize = sampleSize(bounds[0], bounds[1], maxEdge);
        try (InputStream in = zip.getInputStream(entry)) {
            return BitmapFactory.decodeStream(in, null, options);
        } catch (IOException e) {
            return null;
        }
    }

    private static int sampleSize(int width, int height, int maxEdge) {
        int sample = 1;
        int longEdge = Math.max(width, height);
        while (sample < 32 && longEdge / (sample * 2) >= maxEdge) {
            sample *= 2;
        }
        return sample;
    }

    private static int parseBg(String hex) {
        if (hex == null) {
            return 0xFFF4F4F4;
        }
        String text = hex.trim();
        int space = text.indexOf(' ');
        if (space >= 0) {
            text = text.substring(0, space);
        }
        if (text.startsWith("#")) {
            text = text.substring(1);
        }
        if (text.length() < 6) {
            return 0xFFF4F4F4;
        }
        try {
            return 0xFF000000 | Integer.parseInt(text.substring(0, 6), 16);
        } catch (NumberFormatException e) {
            return 0xFFF4F4F4;
        }
    }

    private static int parseInt(String text, int fallback) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static float parseFloat(String text, float fallback) {
        try {
            return Float.parseFloat(text);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static void close(ZipFile zip) {
        if (zip == null) {
            return;
        }
        try {
            zip.close();
        } catch (IOException ignored) {
        }
    }
}
