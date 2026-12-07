package com.example.Flavor;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.Flavor.Models.Recipe;
import com.google.android.material.card.MaterialCardView;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * RecyclerView adapter for recipes featuring DiffUtil updates, metadata badges,
 * author avatar loading, folder quick-actions, and tactile heart/card animations.
 */
public class RecipeAdapter extends RecyclerView.Adapter<RecipeAdapter.ViewHolder> {

    private List<Recipe> recipes;
    private final OnRecipeClickListener clickListener;
    private final OnRecipeLikeListener likeListener;
    @Nullable
    private OnRecipeFolderClickListener folderListener;

    private final Map<String, AuthorProfile> authorCache = new HashMap<>();
    private final DatabaseReference usersRef = FirebaseDatabase.getInstance().getReference("Users");

    private static class AuthorProfile {
        final String displayName;
        final String photoUrl;

        AuthorProfile(String displayName, String photoUrl) {
            this.displayName = displayName;
            this.photoUrl = photoUrl;
        }
    }

    public interface OnRecipeClickListener {
        void onRecipeClick(Recipe recipe);
    }

    public interface OnRecipeLikeListener {
        void onRecipeLike(Recipe recipe, int position, boolean isLiked);
    }

    public interface OnRecipeFolderClickListener {
        void onRecipeFolderClick(Recipe recipe, int position);
    }

    public RecipeAdapter(List<Recipe> recipes,
                         OnRecipeClickListener clickListener,
                         OnRecipeLikeListener likeListener) {
        this(recipes, clickListener, likeListener, null);
    }

    public RecipeAdapter(List<Recipe> recipes,
                         OnRecipeClickListener clickListener,
                         OnRecipeLikeListener likeListener,
                         @Nullable OnRecipeFolderClickListener folderListener) {
        this.recipes = recipes != null ? new ArrayList<>(recipes) : new ArrayList<>();
        this.clickListener = clickListener;
        this.likeListener = likeListener;
        this.folderListener = folderListener;
    }

    public void setOnRecipeFolderClickListener(@Nullable OnRecipeFolderClickListener folderListener) {
        this.folderListener = folderListener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_recipe, parent, false);
        return new ViewHolder(view);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Recipe recipe = recipes.get(position);
        Context context = holder.itemView.getContext();

        holder.titleText.setText(recipe.getTitle());

        boolean compact = AppPreferences.isCompactCards(context);
        if (compact || TextUtils.isEmpty(recipe.getDescription())) {
            holder.descriptionText.setVisibility(View.GONE);
        } else {
            holder.descriptionText.setVisibility(View.VISIBLE);
            holder.descriptionText.setText(recipe.getDescription());
        }

        // Category & AI badges
        holder.categoryBadge.setText(CategoryHelper.getDisplayName(context, recipe.getCategoryId()));
        holder.aiBadge.setVisibility(recipe.isAiGenerated() ? View.VISIBLE : View.GONE);

        // Metadata row (cooking time, difficulty, ingredient count)
        boolean hasTime = recipe.getCookingTimeMinutes() > 0;
        String diffLabel = CategoryHelper.getDifficultyDisplayName(context, recipe.getDifficulty());
        boolean hasDiff = !TextUtils.isEmpty(diffLabel);
        int ingCount = recipe.getIngredientsCount();
        boolean hasIng = ingCount > 0;

        if (hasTime || hasDiff || hasIng) {
            holder.metaRow.setVisibility(View.VISIBLE);
            holder.timeIcon.setVisibility(hasTime ? View.VISIBLE : View.GONE);
            holder.timeText.setVisibility(hasTime ? View.VISIBLE : View.GONE);
            if (hasTime) {
                holder.timeText.setText(context.getString(R.string.cooking_time_fmt, recipe.getCookingTimeMinutes()));
            }
            holder.difficultyText.setVisibility(hasDiff ? View.VISIBLE : View.GONE);
            if (hasDiff) {
                holder.difficultyText.setText(diffLabel);
            }
            holder.ingredientsCountText.setVisibility(hasIng ? View.VISIBLE : View.GONE);
            if (hasIng) {
                holder.ingredientsCountText.setText(context.getString(R.string.ingredients_count_fmt, ingCount));
            }
        } else {
            holder.metaRow.setVisibility(View.GONE);
        }

        // Date & counts
        DateFormat dateFormat = DateFormat.getDateInstance(DateFormat.MEDIUM);
        holder.dateText.setText(dateFormat.format(new Date(recipe.getTimestamp())));
        holder.commentsCountText.setText(String.valueOf(recipe.getCommentsCount()));
        holder.likesCountText.setText(String.valueOf(recipe.getLikesCount()));

        // Author binding
        bindAuthor(holder, context, recipe);

        // Heart & folder icons
        holder.doubleTapHeartOverlay.setVisibility(View.GONE);
        holder.likeButton.setImageResource(recipe.isSaved() ? R.drawable.heart_filled : R.drawable.heart_outline);

        holder.folderButton.setVisibility(folderListener != null ? View.VISIBLE : View.GONE);
        holder.folderButton.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && folderListener != null) {
                folderListener.onRecipeFolderClick(recipes.get(pos), pos);
            }
        });

        holder.likeButton.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos == RecyclerView.NO_POSITION) return;
            Recipe current = recipes.get(pos);
            boolean newLikeState = !current.isSaved();
            current.setSaved(newLikeState);
            holder.likeButton.setImageResource(newLikeState ? R.drawable.heart_filled : R.drawable.heart_outline);
            AnimationHelper.animateHeartButton(holder.likeButton);
            if (likeListener != null) {
                likeListener.onRecipeLike(current, pos, newLikeState);
            }
        });

        // Single-tap opens details, double-tap toggles like with heart burst animation
        GestureDetector detector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(@NonNull MotionEvent e) {
                int pos = holder.getAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && clickListener != null) {
                    clickListener.onRecipeClick(recipes.get(pos));
                }
                return true;
            }

            @Override
            public boolean onDoubleTap(@NonNull MotionEvent e) {
                int pos = holder.getAdapterPosition();
                if (pos == RecyclerView.NO_POSITION) return true;
                Recipe current = recipes.get(pos);
                boolean newLikeState = !current.isSaved();
                current.setSaved(newLikeState);
                holder.likeButton.setImageResource(newLikeState ? R.drawable.heart_filled : R.drawable.heart_outline);
                AnimationHelper.animateHeartButton(holder.likeButton);
                if (newLikeState) {
                    AnimationHelper.animateDoubleTapHeart(holder.doubleTapHeartOverlay);
                }
                if (likeListener != null) {
                    likeListener.onRecipeLike(current, pos, newLikeState);
                }
                return true;
            }
        });

        holder.cardView.setOnTouchListener((v, event) -> {
            if (AppPreferences.isAnimationsEnabled(context)) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    v.animate().scaleX(0.975f).scaleY(0.975f).setDuration(90).start();
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(130).start();
                }
            }
            detector.onTouchEvent(event);
            return false;
        });
        holder.cardView.setOnClickListener(v -> { /* handled by GestureDetector */ });
    }

    private void bindAuthor(@NonNull ViewHolder holder, Context context, Recipe recipe) {
        if (recipe.isAiGenerated() && TextUtils.isEmpty(recipe.getUserId())) {
            holder.boundUserId = null;
            holder.authorText.setText(R.string.ai_chef_author);
            holder.authorAvatarSmall.setImageResource(R.drawable.profile_icon);
            return;
        }

        String userId = recipe.getUserId();
        holder.boundUserId = userId;
        if (TextUtils.isEmpty(userId)) {
            String fallback = !TextUtils.isEmpty(recipe.getUserEmail())
                    ? recipe.getUserEmail() : context.getString(R.string.default_user);
            holder.authorText.setText(fallback);
            holder.authorAvatarSmall.setImageResource(R.drawable.profile_icon);
            return;
        }

        AuthorProfile cached = authorCache.get(userId);
        if (cached != null) {
            holder.authorText.setText(cached.displayName);
            bindAvatar(context, holder.authorAvatarSmall, cached.photoUrl);
            return;
        }

        holder.authorText.setText(R.string.loading);
        holder.authorAvatarSmall.setImageResource(R.drawable.profile_icon);

        usersRef.child(userId).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String nickname = snapshot.child("nickname").getValue(String.class);
                String photoUrl = snapshot.child("photoUrl").getValue(String.class);
                String displayName = !TextUtils.isEmpty(nickname) ? nickname : recipe.getUserEmail();
                if (TextUtils.isEmpty(displayName)) {
                    displayName = context.getString(R.string.default_user);
                }
                AuthorProfile profile = new AuthorProfile(displayName, photoUrl);
                authorCache.put(userId, profile);

                if (userId.equals(holder.boundUserId)) {
                    holder.authorText.setText(profile.displayName);
                    bindAvatar(context, holder.authorAvatarSmall, profile.photoUrl);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (userId.equals(holder.boundUserId)) {
                    holder.authorText.setText(R.string.default_user);
                }
            }
        });
    }

    private void bindAvatar(Context context, ImageView imageView, @Nullable String photoUrl) {
        if (!TextUtils.isEmpty(photoUrl)) {
            Glide.with(context.getApplicationContext())
                    .load(photoUrl)
                    .circleCrop()
                    .placeholder(R.drawable.profile_icon)
                    .into(imageView);
        } else {
            imageView.setImageResource(R.drawable.profile_icon);
        }
    }

    @Override
    public int getItemCount() {
        return recipes == null ? 0 : recipes.size();
    }

    public void updateRecipes(List<Recipe> newRecipes) {
        List<Recipe> incoming = newRecipes != null ? new ArrayList<>(newRecipes) : new ArrayList<>();
        List<Recipe> oldList = this.recipes;
        DiffUtil.DiffResult diffResult = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return oldList.size();
            }

            @Override
            public int getNewListSize() {
                return incoming.size();
            }

            @Override
            public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
                String oldId = oldList.get(oldItemPosition).getId();
                String newId = incoming.get(newItemPosition).getId();
                return oldId != null && oldId.equals(newId);
            }

            @Override
            public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
                return oldList.get(oldItemPosition).hasSameContent(incoming.get(newItemPosition));
            }
        });
        this.recipes = incoming;
        diffResult.dispatchUpdatesTo(this);
    }

    public void updateLikeStatus(int position, boolean isLiked) {
        if (position >= 0 && position < recipes.size()) {
            recipes.get(position).setSaved(isLiked);
            notifyItemChanged(position);
        }
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        MaterialCardView cardView;
        TextView categoryBadge;
        TextView aiBadge;
        ImageButton folderButton;
        ImageButton likeButton;
        TextView titleText;
        TextView descriptionText;
        LinearLayout metaRow;
        ImageView timeIcon;
        TextView timeText;
        TextView difficultyText;
        TextView ingredientsCountText;
        ImageView authorAvatarSmall;
        TextView authorText;
        TextView commentsCountText;
        TextView likesCountText;
        TextView dateText;
        ImageView doubleTapHeartOverlay;
        String boundUserId;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            cardView = (MaterialCardView) itemView;
            categoryBadge = itemView.findViewById(R.id.recipeCategoryBadge);
            aiBadge = itemView.findViewById(R.id.recipeAiBadge);
            folderButton = itemView.findViewById(R.id.folderButton);
            likeButton = itemView.findViewById(R.id.likeButton);
            titleText = itemView.findViewById(R.id.recipeTitle);
            descriptionText = itemView.findViewById(R.id.recipeDescription);
            metaRow = itemView.findViewById(R.id.metaRow);
            timeIcon = itemView.findViewById(R.id.recipeTimeIcon);
            timeText = itemView.findViewById(R.id.recipeTimeText);
            difficultyText = itemView.findViewById(R.id.recipeDifficultyText);
            ingredientsCountText = itemView.findViewById(R.id.recipeIngredientsCountText);
            authorAvatarSmall = itemView.findViewById(R.id.authorAvatarSmall);
            authorText = itemView.findViewById(R.id.recipeAuthor);
            commentsCountText = itemView.findViewById(R.id.recipeCommentsCount);
            likesCountText = itemView.findViewById(R.id.recipeLikesCount);
            dateText = itemView.findViewById(R.id.recipeDate);
            doubleTapHeartOverlay = itemView.findViewById(R.id.doubleTapHeartOverlay);
        }
    }
}
