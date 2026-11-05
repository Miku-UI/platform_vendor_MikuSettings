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
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.android.settings.R;

import com.miku.exsettings.bootanim.MbaPreview;
import com.miku.exsettings.bootanim.MbaStore;

import java.util.ArrayList;
import java.util.List;

/** Grid of built-in and imported packs, with an import action pinned at the end. */
public class BootAnimationPickerFragment extends Fragment {

    private static final int TYPE_PACK = 0;
    private static final int TYPE_IMPORT = 1;

    private final ActivityResultLauncher<Intent> mImportLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) {
                    return;
                }
                Uri uri = result.getData().getData();
                if (uri != null) {
                    importPack(uri);
                }
            });

    private RecyclerView mGrid;
    private GridLayoutManager mLayout;
    private final PackAdapter mAdapter = new PackAdapter();
    private int mGeneration;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.miku_bootanim_picker, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mGrid = view.findViewById(R.id.miku_bootanim_grid);
        mLayout = new GridLayoutManager(requireContext(), 2);
        mGrid.setLayoutManager(mLayout);
        mGrid.setNestedScrollingEnabled(true);
        mGrid.setAdapter(mAdapter);
        int gap = getResources().getDimensionPixelSize(R.dimen.miku_bootanim_grid_gap);
        mGrid.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override
            public void getItemOffsets(@NonNull Rect outRect, @NonNull View child,
                    @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
                outRect.set(gap / 2, gap / 2, gap / 2, gap / 2);
            }
        });
        mGrid.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop,
                oldRight, oldBottom) -> updateSpan());
    }

    @Override
    public void onResume() {
        super.onResume();
        reload();
    }

    private void updateSpan() {
        int total = mGrid.getWidth() - mGrid.getPaddingLeft() - mGrid.getPaddingRight();
        if (total <= 0) {
            return;
        }
        int gap = getResources().getDimensionPixelSize(R.dimen.miku_bootanim_grid_gap);
        int min = getResources().getDimensionPixelSize(R.dimen.miku_bootanim_grid_min);
        int span = Math.max(2, (total + gap) / (min + gap));
        if (mLayout.getSpanCount() != span) {
            mLayout.setSpanCount(span);
        }
    }

    private void reload() {
        final int generation = ++mGeneration;
        final boolean night = isNight();
        final String defaultTitle = getString(R.string.miku_bootanim_default_name);
        MbaPreview.run(() -> {
            List<MbaStore.Pack> packs = MbaStore.list(defaultTitle, night);
            String selected = MbaStore.selectedId();
            Activity activity = getActivity();
            if (activity == null || generation != mGeneration) {
                return;
            }
            activity.runOnUiThread(() -> {
                if (!isAdded() || generation != mGeneration) {
                    return;
                }
                mAdapter.setPacks(packs, selected);
            });
        });
    }

    private void pick(String id) {
        mAdapter.setSelected(id);
        final int generation = ++mGeneration;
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
            Activity activity = getActivity();
            if (activity == null || generation != mGeneration) {
                return;
            }
            activity.runOnUiThread(() -> {
                if (!isAdded() || generation != mGeneration) {
                    return;
                }
                mAdapter.setSelected(id);
            });
        });
    }

    private void importPack(Uri uri) {
        final android.content.Context context = requireContext();
        MbaPreview.run(() -> {
            MbaStore.ImportResult result = MbaStore.importPack(context, uri);
            Activity activity = getActivity();
            if (activity == null) {
                return;
            }
            activity.runOnUiThread(() -> {
                if (!isAdded()) {
                    return;
                }
                if (result.error == MbaStore.ERR_TYPE) {
                    Toast.makeText(activity, R.string.miku_bootanim_import_not_mba,
                            Toast.LENGTH_SHORT).show();
                } else if (result.error != MbaStore.OK) {
                    Toast.makeText(activity, R.string.miku_bootanim_import_failed,
                            Toast.LENGTH_SHORT).show();
                }
                reload();
            });
        });
    }

    private void launchImporter() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {
                "application/zip",
                "application/octet-stream",
                "application/x-zip-compressed",
        });
        mImportLauncher.launch(intent);
    }

    private boolean isNight() {
        int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES;
    }

    private final class PackAdapter extends RecyclerView.Adapter<PackAdapter.Holder> {
        private final List<MbaStore.Pack> mPacks = new ArrayList<>();
        private String mSelectedId = MbaStore.DEFAULT_ID;

        void setPacks(List<MbaStore.Pack> packs, String selectedId) {
            mPacks.clear();
            mPacks.addAll(packs);
            mSelectedId = selectedId;
            notifyDataSetChanged();
        }

        void setSelected(String selectedId) {
            mSelectedId = selectedId;
            notifyDataSetChanged();
        }

        @Override
        public int getItemViewType(int position) {
            return position == mPacks.size() ? TYPE_IMPORT : TYPE_PACK;
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(
                    R.layout.miku_bootanim_grid_item, parent, false);
            return new Holder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            if (getItemViewType(position) == TYPE_IMPORT) {
                holder.title.setText(R.string.miku_bootanim_import);
                holder.image.setImageBitmap(null);
                holder.image.setTag(null);
                holder.importIcon.setVisibility(View.VISIBLE);
                holder.check.setVisibility(View.GONE);
                holder.itemView.setOnClickListener(v -> launchImporter());
                return;
            }
            MbaStore.Pack pack = mPacks.get(position);
            holder.title.setText(pack.title);
            holder.importIcon.setVisibility(View.GONE);
            holder.check.setVisibility(pack.id.equals(mSelectedId) ? View.VISIBLE : View.GONE);
            holder.image.setTag(pack.path);
            holder.itemView.setOnClickListener(v -> pick(pack.id));
            MbaPreview.load(pack.path, frames -> {
                if (!pack.path.equals(holder.image.getTag()) || frames == null) {
                    return;
                }
                holder.image.setImageBitmap(frames.thumb);
            });
        }

        @Override
        public int getItemCount() {
            return mPacks.size() + 1;
        }

        final class Holder extends RecyclerView.ViewHolder {
            final ImageView image;
            final ImageView importIcon;
            final View check;
            final TextView title;

            Holder(@NonNull View itemView) {
                super(itemView);
                image = itemView.findViewById(R.id.miku_bootanim_grid_image);
                importIcon = itemView.findViewById(R.id.miku_bootanim_grid_import);
                check = itemView.findViewById(R.id.miku_bootanim_grid_check);
                title = itemView.findViewById(R.id.miku_bootanim_grid_title);
            }
        }
    }
}
