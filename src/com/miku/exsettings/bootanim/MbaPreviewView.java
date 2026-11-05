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
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.View;

import androidx.annotation.Nullable;

/** Plays the boot-animation marquee at the pack's own speed. */
public class MbaPreviewView extends View {

    private final Paint mPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final Choreographer.FrameCallback mFrame = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!mPlaying) {
                return;
            }
            invalidate();
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    private MbaPreview.Clip mClip;
    private long mStartNs;
    private boolean mPlaying;

    public MbaPreviewView(Context context) {
        this(context, null);
    }

    public MbaPreviewView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public void setClip(@Nullable MbaPreview.Clip clip) {
        mClip = clip;
        mStartNs = System.nanoTime();
        invalidate();
        if (clip != null && clip.tile != null) {
            start();
        } else {
            stop();
        }
    }

    public float sceneAspect() {
        if (mClip == null || mClip.sceneH <= 0) {
            return 1080f / 2160f;
        }
        return mClip.sceneW / (float) mClip.sceneH;
    }

    public void setPlaying(boolean playing) {
        if (playing) {
            start();
        } else {
            stop();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (mClip != null && mClip.tile != null) {
            start();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE && mClip != null && mClip.tile != null) {
            start();
        } else {
            stop();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        MbaPreview.Clip clip = mClip;
        if (clip == null || getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        canvas.drawColor(clip.background);
        float sx = getWidth() / (float) clip.sceneW;
        float sy = getHeight() / (float) clip.sceneH;
        canvas.save();
        canvas.scale(sx, sy);
        canvas.clipRect(0f, 0f, clip.sceneW, clip.sceneH);
        if (clip.tile != null) {
            drawMarquee(canvas, clip, offset(clip));
        }
        drawForeground(canvas, clip);
        canvas.restore();
    }

    private void start() {
        if (mPlaying || mClip == null || mClip.tile == null || !isAttachedToWindow()) {
            return;
        }
        if (getWindowVisibility() != VISIBLE) {
            return;
        }
        mPlaying = true;
        Choreographer.getInstance().postFrameCallback(mFrame);
    }

    private void stop() {
        mPlaying = false;
        Choreographer.getInstance().removeFrameCallback(mFrame);
    }

    private float offset(MbaPreview.Clip clip) {
        float period = Math.max(1f, clip.tile.getWidth() + clip.gapX);
        float speed = Math.max(10f, Math.min(600f, clip.speed));
        int fps = Math.max(1, clip.fps);
        int loopFrames = Math.round((period / speed) * fps);
        if (loopFrames < 2) {
            loopFrames = 2;
        }
        float loopT = loopFrames / (float) fps;
        float elapsed = (System.nanoTime() - mStartNs) / 1_000_000_000f;
        float localT = elapsed % loopT;
        if (localT < 0f) {
            localT += loopT;
        }
        return (localT / loopT) * period;
    }

    private void drawMarquee(Canvas canvas, MbaPreview.Clip clip, float offset) {
        int tileW = clip.tile.getWidth();
        int tileH = clip.tile.getHeight();
        float period = Math.max(1f, tileW + clip.gapX);
        float pitch = tileH + clip.gapY;
        float blockH = clip.rows * tileH + Math.max(0, clip.rows - 1) * clip.gapY;
        float startY = Math.round((clip.sceneH - blockH) / 2f);
        float shift = offset % period;
        if (shift < 0f) {
            shift += period;
        }
        for (int i = 0; i < clip.rows; i++) {
            float y = startY + i * pitch;
            if (y + tileH < 0f || y > clip.sceneH) {
                continue;
            }
            boolean goingLeft = (i % 2) == 0;
            float x = goingLeft ? -shift : shift - period;
            for (; x < clip.sceneW; x += period) {
                mRect.set(x, y, x + tileW, y + tileH);
                canvas.drawBitmap(clip.tile, null, mRect, mPaint);
            }
        }
    }

    private void drawForeground(Canvas canvas, MbaPreview.Clip clip) {
        if (!clip.fgOn || clip.foreground == null || clip.fgOrigW <= 0 || clip.fgOrigH <= 0) {
            return;
        }
        float dw = clip.fgOrigW * clip.fgScale;
        float dh = clip.fgOrigH * clip.fgScale;
        float x = clip.fgX - dw / 2f;
        float y = clip.fgY - dh / 2f;
        mRect.set(x, y, x + dw, y + dh);
        canvas.drawBitmap(clip.foreground, null, mRect, mPaint);
    }
}
