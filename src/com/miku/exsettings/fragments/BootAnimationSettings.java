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

package com.miku.exsettings.fragments;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Outline;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.core.SubSettingLauncher;

import com.miku.exsettings.bootanim.MbaPreview;
import com.miku.exsettings.bootanim.MbaPreviewView;
import com.miku.exsettings.bootanim.MbaStore;
import com.miku.exsettings.bootanim.MikuBootAnimEntry;

import java.util.List;

/** Boot-animation picker laid out like the wallpaper customization screen. */
public class BootAnimationSettings extends Fragment implements MikuBootAnimEntry.Listener {

    private View mHeader;
    private MbaPreviewView mPreview;
    private MikuBootAnimEntry mEntry;
    private int mGeneration;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.miku_bootanim_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mHeader = view.findViewById(R.id.miku_bootanim_preview_header);
        mPreview = view.findViewById(R.id.miku_bootanim_preview);
        mEntry = view.findViewById(R.id.miku_bootanim_entry);
        mEntry.setListener(this);
        mPreview.setClipToOutline(true);
        mPreview.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View outlined, Outline outline) {
                outline.setRoundRect(0, 0, outlined.getWidth(), outlined.getHeight(),
                        outlined.getWidth() * 0.12f);
            }
        });
        mHeader.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop,
                oldRight, oldBottom) -> layoutPreview());
    }

    @Override
    public void onResume() {
        super.onResume();
        Activity activity = getActivity();
        if (activity != null) {
            activity.setTitle(R.string.miku_bootanim_settings_title);
        }
        reload();
    }

    @Override
    public void onMore() {
        new SubSettingLauncher(requireContext())
                .setDestination(BootAnimationPickerFragment.class.getName())
                .setTitleRes(R.string.miku_bootanim_more)
                .setSourceMetricsCategory(MetricsProto.MetricsEvent.MIKU)
                .launch();
    }

    @Override
    public void onPick(String id) {
        mEntry.setSelected(id);
        final int generation = ++mGeneration;
        final boolean night = isNight();
        MbaPreview.run(() -> {
            if (!MbaStore.select(id)) {
                Activity activity = getActivity();
                if (activity != null) {
                    activity.runOnUiThread(() -> {
                        if (isAdded()) {
                            reload();
                        }
                    });
                }
                return;
            }
            if (!isAdded() || generation != mGeneration) {
                return;
            }
            String path = MbaStore.pathFor(id, night);
            MbaPreview.load(path, frames -> {
                if (!isAdded() || generation != mGeneration) {
                    return;
                }
                mEntry.setSelected(id);
                applyClip(frames == null ? null : frames.clip);
            });
        });
    }

    private void reload() {
        final int generation = ++mGeneration;
        final boolean night = isNight();
        final String defaultTitle = getString(R.string.miku_bootanim_default_name);
        MbaPreview.run(() -> {
            List<MbaStore.Pack> packs = MbaStore.list(defaultTitle, night);
            String selected = MbaStore.selectedId();
            String path = MbaStore.pathFor(selected, night);
            Activity activity = getActivity();
            if (activity == null || generation != mGeneration) {
                return;
            }
            activity.runOnUiThread(() -> {
                if (!isAdded() || generation != mGeneration) {
                    return;
                }
                mEntry.setPacks(packs, selected);
            });
            MbaPreview.load(path, frames -> {
                if (!isAdded() || generation != mGeneration) {
                    return;
                }
                applyClip(frames == null ? null : frames.clip);
            });
        });
    }

    @Override
    public void onPause() {
        if (mPreview != null) {
            mPreview.setPlaying(false);
        }
        super.onPause();
    }

    private void applyClip(@Nullable MbaPreview.Clip clip) {
        mPreview.setClip(clip);
        layoutPreview();
    }

    private void layoutPreview() {
        if (mHeader.getWidth() == 0 || mHeader.getHeight() == 0) {
            return;
        }
        int maxW = mHeader.getWidth() - mHeader.getPaddingLeft() - mHeader.getPaddingRight();
        int maxH = mHeader.getHeight() - mHeader.getPaddingTop() - mHeader.getPaddingBottom();
        if (maxW <= 0 || maxH <= 0) {
            return;
        }
        float aspect = mPreview.sceneAspect();
        int width = maxW;
        int height = Math.round(width / aspect);
        if (height > maxH) {
            height = maxH;
            width = Math.round(height * aspect);
        }
        ViewGroup.LayoutParams lp = mPreview.getLayoutParams();
        if (lp.width != width || lp.height != height) {
            lp.width = width;
            lp.height = height;
            mPreview.setLayoutParams(lp);
        }
    }

    private boolean isNight() {
        int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES;
    }
}
