package com.example.Flavor;

import android.content.Context;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.Flavor.Models.Comment;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Adapter displaying comments under a recipe with author avatar, timestamp, and owner delete action.
 */
public class CommentAdapter extends RecyclerView.Adapter<CommentAdapter.ViewHolder> {

    public interface OnCommentDeleteListener {
        void onDeleteComment(Comment comment);
    }

    private final List<Comment> comments = new ArrayList<>();
    @Nullable
    private String currentUserId;
    @Nullable
    private String recipeOwnerId;
    private final OnCommentDeleteListener deleteListener;

    public CommentAdapter(@Nullable String currentUserId,
                          @Nullable String recipeOwnerId,
                          OnCommentDeleteListener deleteListener) {
        this.currentUserId = currentUserId;
        this.recipeOwnerId = recipeOwnerId;
        this.deleteListener = deleteListener;
    }

    public void setCurrentUserId(@Nullable String currentUserId) {
        this.currentUserId = currentUserId;
        notifyDataSetChanged();
    }

    public void updateComments(List<Comment> newComments) {
        comments.clear();
        if (newComments != null) {
            comments.addAll(newComments);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_comment, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Comment comment = comments.get(position);
        Context context = holder.itemView.getContext();

        String authorName = !TextUtils.isEmpty(comment.getUserNickname())
                ? comment.getUserNickname() : context.getString(R.string.default_user);
        holder.authorText.setText(authorName);
        holder.bodyText.setText(comment.getText());

        DateFormat df = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
        holder.dateText.setText(df.format(new Date(comment.getTimestamp())));

        if (!TextUtils.isEmpty(comment.getUserPhotoUrl())) {
            Glide.with(context.getApplicationContext())
                    .load(comment.getUserPhotoUrl())
                    .circleCrop()
                    .placeholder(R.drawable.profile_icon)
                    .into(holder.avatarView);
        } else {
            holder.avatarView.setImageResource(R.drawable.profile_icon);
        }

        boolean canDelete = currentUserId != null && (currentUserId.equals(comment.getUserId())
                || currentUserId.equals(recipeOwnerId));
        holder.deleteButton.setVisibility(canDelete ? View.VISIBLE : View.GONE);
        holder.deleteButton.setOnClickListener(v -> {
            if (deleteListener != null) {
                deleteListener.onDeleteComment(comment);
            }
        });
    }

    @Override
    public int getItemCount() {
        return comments.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        ImageView avatarView;
        TextView authorText;
        TextView dateText;
        TextView bodyText;
        ImageButton deleteButton;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            avatarView = itemView.findViewById(R.id.commentAvatar);
            authorText = itemView.findViewById(R.id.commentAuthor);
            dateText = itemView.findViewById(R.id.commentDate);
            bodyText = itemView.findViewById(R.id.commentText);
            deleteButton = itemView.findViewById(R.id.commentDeleteButton);
        }
    }
}
