package com.example.Flavor;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.Flavor.Models.Comment;
import com.example.Flavor.Models.Recipe;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * Displays complete recipe details, folder saving actions, AI community publish button, and real-time comments.
 */
public class RecipeDetailFragment extends Fragment {

    private static final String ARG_RECIPE = "recipe";

    private Recipe recipe;
    private FirebaseAuth auth;
    private DatabaseReference savedRef;
    private DatabaseReference usersRef;
    private DatabaseReference commentsRef;
    private DatabaseReference recipesRef;
    private ValueEventListener commentsListener;

    private ImageButton likeButton;
    private ImageButton folderButton;
    private MaterialButton publishAiButton;
    private TextView commentsHeaderTitle;
    private TextView emptyCommentsText;
    private TextInputEditText commentInput;
    private MaterialButton sendCommentButton;
    private RecyclerView commentsRecyclerView;
    private CommentAdapter commentAdapter;

    private boolean isSaved = false;

    public static RecipeDetailFragment newInstance(Recipe recipe) {
        RecipeDetailFragment fragment = new RecipeDetailFragment();
        Bundle args = new Bundle();
        args.putSerializable(ARG_RECIPE, recipe);
        fragment.setArguments(args);
        return fragment;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_recipe_detail, container, false);

        if (getArguments() != null) {
            recipe = (Recipe) getArguments().getSerializable(ARG_RECIPE);
        }

        auth = FirebaseAuth.getInstance();
        FirebaseDatabase db = FirebaseDatabase.getInstance();
        savedRef = db.getReference("SavedRecipes");
        usersRef = db.getReference("Users");
        commentsRef = db.getReference("Comments");
        recipesRef = db.getReference("Recipes");

        TextView detailTitle = view.findViewById(R.id.detailTitle);
        TextView detailDescription = view.findViewById(R.id.detailDescription);
        TextView detailIngredients = view.findViewById(R.id.detailIngredients);
        TextView detailInstructions = view.findViewById(R.id.detailInstructions);
        TextView authorName = view.findViewById(R.id.authorName);
        ImageView authorAvatar = view.findViewById(R.id.authorAvatar);
        TextView detailDate = view.findViewById(R.id.detailDate);
        TextView detailCategory = view.findViewById(R.id.detailCategory);
        TextView detailAiBadge = view.findViewById(R.id.detailAiBadge);

        LinearLayout detailMetaRow = view.findViewById(R.id.detailMetaRow);
        TextView detailTimeBadge = view.findViewById(R.id.detailTimeBadge);
        TextView detailDifficultyBadge = view.findViewById(R.id.detailDifficultyBadge);
        TextView detailIngredientsBadge = view.findViewById(R.id.detailIngredientsBadge);

        publishAiButton = view.findViewById(R.id.publishAiRecipeButton);
        likeButton = view.findViewById(R.id.likeButtonDetail);
        folderButton = view.findViewById(R.id.folderButtonDetail);
        ImageButton backButton = view.findViewById(R.id.backButton);

        commentsHeaderTitle = view.findViewById(R.id.commentsHeaderTitle);
        emptyCommentsText = view.findViewById(R.id.emptyCommentsText);
        commentInput = view.findViewById(R.id.commentInput);
        sendCommentButton = view.findViewById(R.id.sendCommentButton);
        commentsRecyclerView = view.findViewById(R.id.commentsRecyclerView);

        commentsRecyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
        FirebaseUser currentUser = auth.getCurrentUser();
        commentAdapter = new CommentAdapter(
                currentUser != null ? currentUser.getUid() : null,
                recipe != null ? recipe.getUserId() : null,
                this::confirmDeleteComment
        );
        commentsRecyclerView.setAdapter(commentAdapter);
        commentsHeaderTitle.setText(getString(R.string.comments_header_fmt, 0));

        if (recipe != null) {
            detailCategory.setText(CategoryHelper.getDisplayName(requireContext(), recipe.getCategoryId()));
            detailAiBadge.setVisibility(recipe.isAiGenerated() ? View.VISIBLE : View.GONE);
            detailTitle.setText(recipe.getTitle());
            detailDescription.setText(recipe.getDescription());

            // Format ingredients cleanly
            String ingredients = recipe.getIngredients();
            if (!TextUtils.isEmpty(ingredients)) {
                StringBuilder formatted = new StringBuilder();
                String[] lines = ingredients.split("\\r?\\n");
                for (String line : lines) {
                    if (!line.trim().isEmpty()) {
                        formatted.append("• ").append(line.trim()).append("\n");
                    }
                }
                detailIngredients.setText(formatted.toString().trim());
            }

            detailInstructions.setText(recipe.getInstructions());

            // Metadata badges
            boolean hasTime = recipe.getCookingTimeMinutes() > 0;
            String diffText = CategoryHelper.getDifficultyDisplayName(requireContext(), recipe.getDifficulty());
            boolean hasDiff = !TextUtils.isEmpty(diffText);
            int ingCount = recipe.getIngredientsCount();
            boolean hasIng = ingCount > 0;

            if (hasTime || hasDiff || hasIng) {
                detailMetaRow.setVisibility(View.VISIBLE);
                if (hasTime) {
                    detailTimeBadge.setVisibility(View.VISIBLE);
                    detailTimeBadge.setText(getString(R.string.cooking_time_fmt, recipe.getCookingTimeMinutes()));
                }
                if (hasDiff) {
                    detailDifficultyBadge.setVisibility(View.VISIBLE);
                    detailDifficultyBadge.setText(diffText);
                }
                if (hasIng) {
                    detailIngredientsBadge.setVisibility(View.VISIBLE);
                    detailIngredientsBadge.setText(getString(R.string.ingredients_count_fmt, ingCount));
                }
            }

            DateFormat df = DateFormat.getDateInstance(DateFormat.MEDIUM);
            detailDate.setText(df.format(new Date(recipe.getTimestamp())));

            loadAuthorInfo(authorName, authorAvatar);

            isSaved = recipe.isSaved();
            updateLikeIcon();
            if (currentUser != null && !TextUtils.isEmpty(recipe.getId())) {
                savedRef.child(currentUser.getUid()).child(recipe.getId())
                        .addListenerForSingleValueEvent(new ValueEventListener() {
                            @Override
                            public void onDataChange(@NonNull DataSnapshot snapshot) {
                                if (!isAdded()) return;
                                isSaved = snapshot.exists();
                                recipe.setSaved(isSaved);
                                updateLikeIcon();
                            }

                            @Override
                            public void onCancelled(@NonNull DatabaseError error) {}
                        });
            }

            if (recipe.isAiGenerated() && TextUtils.isEmpty(recipe.getUserId())) {
                publishAiButton.setVisibility(View.VISIBLE);
                publishAiButton.setOnClickListener(v -> publishAiRecipeToCommunity());
            }

            listenToComments();
        }

        likeButton.setOnClickListener(v -> toggleSave());
        folderButton.setOnClickListener(v -> {
            if (recipe != null) {
                FolderManager.showSaveToFolderSheet(requireContext(), recipe, savedNow -> {
                    if (!isAdded()) return;
                    isSaved = savedNow;
                    updateLikeIcon();
                });
            }
        });
        sendCommentButton.setOnClickListener(v -> postComment());
        backButton.setOnClickListener(v -> {
            if (getActivity() != null) {
                getActivity().getSupportFragmentManager().popBackStack();
            }
        });

        return view;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (commentsListener != null && recipe != null && !TextUtils.isEmpty(recipe.getId())) {
            commentsRef.child(recipe.getId()).removeEventListener(commentsListener);
            commentsListener = null;
        }
    }

    private void loadAuthorInfo(TextView authorName, ImageView authorAvatar) {
        if (recipe.isAiGenerated() && TextUtils.isEmpty(recipe.getUserId())) {
            authorName.setText(R.string.ai_chef_author);
            return;
        }
        String userId = recipe.getUserId();
        if (TextUtils.isEmpty(userId)) {
            authorName.setText(!TextUtils.isEmpty(recipe.getUserEmail())
                    ? recipe.getUserEmail() : getString(R.string.anonymous));
            return;
        }
        usersRef.child(userId).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!isAdded() || getContext() == null) return;
                String nickname = snapshot.child("nickname").getValue(String.class);
                String photoUrl = snapshot.child("photoUrl").getValue(String.class);
                if (!TextUtils.isEmpty(nickname)) {
                    authorName.setText(nickname);
                } else {
                    String email = snapshot.child("email").getValue(String.class);
                    authorName.setText(!TextUtils.isEmpty(email) ? email : getString(R.string.default_user));
                }
                if (!TextUtils.isEmpty(photoUrl)) {
                    Glide.with(requireContext().getApplicationContext())
                            .load(photoUrl)
                            .circleCrop()
                            .placeholder(R.drawable.profile_icon)
                            .into(authorAvatar);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (isAdded()) authorName.setText(R.string.default_user);
            }
        });
    }

    private void updateLikeIcon() {
        if (likeButton != null) {
            likeButton.setImageResource(isSaved ? R.drawable.heart_filled : R.drawable.heart_outline);
        }
    }

    private void toggleSave() {
        if (recipe == null) return;
        FirebaseUser currentUser = auth.getCurrentUser();
        if (currentUser == null) {
            Toast.makeText(getContext(), R.string.login_to_save, Toast.LENGTH_SHORT).show();
            return;
        }

        boolean nextSaved = !isSaved;
        isSaved = nextSaved;
        recipe.setSaved(nextSaved);
        updateLikeIcon();
        AnimationHelper.animateHeartButton(likeButton);

        FolderManager.toggleSaveRecipe(requireContext(), recipe, nextSaved, new FolderManager.OnSaveResultListener() {
            @Override
            public void onComplete(boolean savedNow) {
                if (!isAdded()) return;
                Toast.makeText(getContext(),
                        savedNow ? R.string.saved_to_favorites : R.string.removed_from_saved,
                        Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onFailure(String message) {
                if (!isAdded()) return;
                isSaved = !nextSaved;
                recipe.setSaved(isSaved);
                updateLikeIcon();
                Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void publishAiRecipeToCommunity() {
        FirebaseUser currentUser = auth.getCurrentUser();
        if (currentUser == null) {
            Toast.makeText(getContext(), R.string.login_to_save, Toast.LENGTH_SHORT).show();
            return;
        }
        String newId = recipesRef.push().getKey();
        if (newId == null) return;

        publishAiButton.setEnabled(false);
        Recipe communityCopy = new Recipe(
                recipe.getTitle(),
                recipe.getDescription(),
                recipe.getIngredients(),
                recipe.getInstructions(),
                recipe.getCategoryId(),
                currentUser.getUid(),
                currentUser.getEmail()
        );
        communityCopy.setId(newId);
        communityCopy.setCookingTimeMinutes(recipe.getCookingTimeMinutes());
        communityCopy.setDifficulty(recipe.getDifficulty());
        communityCopy.setAiGenerated(true);

        recipesRef.child(newId).setValue(communityCopy.toMap())
                .addOnSuccessListener(unused -> {
                    if (!isAdded()) return;
                    publishAiButton.setVisibility(View.GONE);
                    Toast.makeText(getContext(), R.string.ai_recipe_published, Toast.LENGTH_SHORT).show();
                    if (getActivity() instanceof MainActivity) {
                        ((MainActivity) getActivity()).refreshFeed();
                    }
                })
                .addOnFailureListener(e -> {
                    if (!isAdded()) return;
                    publishAiButton.setEnabled(true);
                    Toast.makeText(getContext(), getString(R.string.error_fmt, e.getMessage()), Toast.LENGTH_SHORT).show();
                });
    }

    private void listenToComments() {
        if (recipe == null || TextUtils.isEmpty(recipe.getId())) return;
        commentsListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!isAdded()) return;
                List<Comment> list = new ArrayList<>();
                for (DataSnapshot ds : snapshot.getChildren()) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> map = (Map<String, Object>) ds.getValue();
                    if (map != null) {
                        Comment c = new Comment(map);
                        c.setId(ds.getKey());
                        list.add(c);
                    }
                }
                Collections.sort(list, (a, b) -> Long.compare(b.getTimestamp(), a.getTimestamp()));
                commentAdapter.updateComments(list);
                commentsHeaderTitle.setText(getString(R.string.comments_header_fmt, list.size()));
                emptyCommentsText.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {}
        };
        commentsRef.child(recipe.getId()).addValueEventListener(commentsListener);
    }

    private void postComment() {
        FirebaseUser currentUser = auth.getCurrentUser();
        if (currentUser == null) {
            Toast.makeText(getContext(), R.string.login_to_comment, Toast.LENGTH_SHORT).show();
            return;
        }
        String text = commentInput.getText() != null ? commentInput.getText().toString().trim() : "";
        if (text.isEmpty() || recipe == null || TextUtils.isEmpty(recipe.getId())) return;

        sendCommentButton.setEnabled(false);
        String uid = currentUser.getUid();

        usersRef.child(uid).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!isAdded()) return;
                String nick = snapshot.child("nickname").getValue(String.class);
                String photoUrl = snapshot.child("photoUrl").getValue(String.class);
                if (TextUtils.isEmpty(nick)) {
                    nick = !TextUtils.isEmpty(currentUser.getEmail())
                            ? currentUser.getEmail() : getString(R.string.default_user);
                }

                String commentId = commentsRef.child(recipe.getId()).push().getKey();
                if (commentId == null) {
                    sendCommentButton.setEnabled(true);
                    return;
                }

                Comment comment = new Comment(
                        commentId,
                        recipe.getId(),
                        uid,
                        nick,
                        photoUrl != null ? photoUrl : "",
                        text,
                        System.currentTimeMillis()
                );

                commentsRef.child(recipe.getId()).child(commentId).setValue(comment.toMap())
                        .addOnSuccessListener(unused -> {
                            if (!isAdded()) return;
                            commentInput.setText("");
                            sendCommentButton.setEnabled(true);
                            Toast.makeText(getContext(), R.string.comment_posted, Toast.LENGTH_SHORT).show();
                            syncCommentsCount();
                        })
                        .addOnFailureListener(e -> {
                            if (!isAdded()) return;
                            sendCommentButton.setEnabled(true);
                            Toast.makeText(getContext(), getString(R.string.error_fmt, e.getMessage()), Toast.LENGTH_SHORT).show();
                        });
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (isAdded()) sendCommentButton.setEnabled(true);
            }
        });
    }

    private void confirmDeleteComment(Comment comment) {
        if (recipe == null || comment == null || TextUtils.isEmpty(comment.getId())) return;
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.delete_comment_title)
                .setMessage(R.string.delete_comment_message)
                .setPositiveButton(R.string.delete_button, (d, w) -> {
                    commentsRef.child(recipe.getId()).child(comment.getId()).removeValue()
                            .addOnSuccessListener(unused -> syncCommentsCount());
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void syncCommentsCount() {
        if (recipe == null || TextUtils.isEmpty(recipe.getId()) || recipe.isAiGenerated()) return;
        commentsRef.child(recipe.getId()).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                long count = snapshot.getChildrenCount();
                recipesRef.child(recipe.getId()).child("commentsCount").setValue(count);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {}
        });
    }
}
