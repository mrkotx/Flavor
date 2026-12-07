package com.example.Flavor;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.Flavor.Models.RecipeFolder;
import com.google.android.material.card.MaterialCardView;

import java.util.ArrayList;
import java.util.List;

/**
 * Horizontal folder card adapter supporting virtual ("All Saved", "Uncategorized") and custom folders.
 */
public class FolderCardAdapter extends RecyclerView.Adapter<FolderCardAdapter.ViewHolder> {

    public static final String ID_ALL = "__ALL__";
    public static final String ID_UNCATEGORIZED = "__UNCATEGORIZED__";

    public static class FolderEntry {
        public final String id;
        public final String emoji;
        public final String name;
        public final int count;
        @Nullable
        public final RecipeFolder customFolder;

        public FolderEntry(String id, String emoji, String name, int count, @Nullable RecipeFolder customFolder) {
            this.id = id;
            this.emoji = emoji;
            this.name = name;
            this.count = count;
            this.customFolder = customFolder;
        }
    }

    public interface OnFolderSelectListener {
        void onFolderSelected(FolderEntry entry);
    }

    public interface OnFolderOptionsListener {
        void onFolderOptions(RecipeFolder folder);
    }

    private final List<FolderEntry> entries = new ArrayList<>();
    private String selectedId = ID_ALL;
    private final OnFolderSelectListener selectListener;
    private final OnFolderOptionsListener optionsListener;

    public FolderCardAdapter(OnFolderSelectListener selectListener,
                             OnFolderOptionsListener optionsListener) {
        this.selectListener = selectListener;
        this.optionsListener = optionsListener;
    }

    public void setSelectedId(String selectedId) {
        this.selectedId = selectedId != null ? selectedId : ID_ALL;
        notifyDataSetChanged();
    }

    public String getSelectedId() {
        return selectedId;
    }

    public void updateEntries(List<FolderEntry> newEntries) {
        entries.clear();
        if (newEntries != null) {
            entries.addAll(newEntries);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_folder_card, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        FolderEntry entry = entries.get(position);
        Context context = holder.itemView.getContext();
        boolean isSelected = entry.id.equals(selectedId);

        holder.emojiView.setText(entry.emoji);
        holder.nameView.setText(entry.name);
        holder.countView.setText(context.getString(R.string.recipes_count_fmt, entry.count));

        holder.cardView.setCardBackgroundColor(ContextCompat.getColor(context,
                isSelected ? R.color.active_button : R.color.surface));
        holder.cardView.setStrokeColor(ContextCompat.getColor(context,
                isSelected ? R.color.active_button : R.color.border_light));

        holder.nameView.setTextColor(ContextCompat.getColor(context,
                isSelected ? R.color.white : R.color.text_primary));
        holder.countView.setTextColor(ContextCompat.getColor(context,
                isSelected ? R.color.text_on_primary : R.color.text_muted));

        boolean isCustom = entry.customFolder != null;
        holder.moreButton.setVisibility(isCustom ? View.VISIBLE : View.GONE);
        if (isCustom) {
            holder.moreButton.setColorFilter(ContextCompat.getColor(context,
                    isSelected ? R.color.white : R.color.text_muted));
            holder.moreButton.setOnClickListener(v -> {
                if (optionsListener != null) optionsListener.onFolderOptions(entry.customFolder);
            });
            holder.cardView.setOnLongClickListener(v -> {
                if (optionsListener != null) optionsListener.onFolderOptions(entry.customFolder);
                return true;
            });
        } else {
            holder.cardView.setOnLongClickListener(null);
        }

        holder.cardView.setOnClickListener(v -> {
            selectedId = entry.id;
            notifyDataSetChanged();
            if (selectListener != null) {
                selectListener.onFolderSelected(entry);
            }
        });
    }

    @Override
    public int getItemCount() {
        return entries.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        MaterialCardView cardView;
        TextView emojiView;
        TextView nameView;
        TextView countView;
        ImageButton moreButton;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            cardView = (MaterialCardView) itemView;
            emojiView = itemView.findViewById(R.id.folderEmoji);
            nameView = itemView.findViewById(R.id.folderName);
            countView = itemView.findViewById(R.id.folderCount);
            moreButton = itemView.findViewById(R.id.folderMoreButton);
        }
    }
}
