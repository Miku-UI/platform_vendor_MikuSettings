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
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.android.settings.R;

import java.util.ArrayList;
import java.util.List;

/** Horizontal list of boot-animation packs plus the button that opens the full grid. */
public class MikuBootAnimEntry extends FrameLayout {

    public interface Listener {
        void onMore();

        void onPick(String id);
    }

    private final PackAdapter mAdapter = new PackAdapter();

    public MikuBootAnimEntry(@NonNull Context context) {
        this(context, null);
    }

    public MikuBootAnimEntry(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        LayoutInflater.from(context).inflate(R.layout.miku_bootanim_entry, this, true);
        TextView more = requireViewById(R.id.miku_bootanim_more_button);
        RecyclerView carousel = requireViewById(R.id.miku_bootanim_carousel);
        carousel.setLayoutManager(new LinearLayoutManager(
                context, LinearLayoutManager.HORIZONTAL, false));
        carousel.setAdapter(mAdapter);
        carousel.setNestedScrollingEnabled(false);
        more.setOnClickListener(v -> {
            if (mAdapter.mListener != null) {
                mAdapter.mListener.onMore();
            }
        });
    }

    public void setListener(@Nullable Listener listener) {
        mAdapter.mListener = listener;
    }

    public void setPacks(List<MbaStore.Pack> packs, String selectedId) {
        mAdapter.mPacks.clear();
        if (packs != null) {
            mAdapter.mPacks.addAll(packs);
        }
        mAdapter.mSelectedId = selectedId;
        mAdapter.notifyDataSetChanged();
    }

    public void setSelected(String selectedId) {
        mAdapter.mSelectedId = selectedId;
        mAdapter.notifyDataSetChanged();
    }

    private static final class PackAdapter extends RecyclerView.Adapter<PackAdapter.Holder> {
        private final List<MbaStore.Pack> mPacks = new ArrayList<>();
        private String mSelectedId = MbaStore.DEFAULT_ID;
        private Listener mListener;

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull android.view.ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(
                    R.layout.miku_bootanim_carousel_tile, parent, false);
            return new Holder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            MbaStore.Pack pack = mPacks.get(position);
            holder.image.setTag(pack.path);
            holder.itemView.setContentDescription(pack.title);
            holder.stroke.setVisibility(pack.id.equals(mSelectedId) ? VISIBLE : GONE);
            holder.itemView.setOnClickListener(v -> {
                if (mListener != null) {
                    mListener.onPick(pack.id);
                }
            });
            MbaPreview.load(pack.path, frames -> {
                if (!pack.path.equals(holder.image.getTag()) || frames == null) {
                    return;
                }
                holder.image.setImageBitmap(frames.thumb);
            });
        }

        @Override
        public int getItemCount() {
            return mPacks.size();
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final ImageView image;
            final View stroke;

            Holder(@NonNull View itemView) {
                super(itemView);
                image = itemView.findViewById(R.id.miku_bootanim_carousel_image);
                stroke = itemView.findViewById(R.id.miku_bootanim_carousel_stroke);
            }
        }
    }
}
