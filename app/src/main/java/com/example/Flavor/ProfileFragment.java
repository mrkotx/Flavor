package com.example.Flavor;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.Flavor.Models.Recipe;
import com.example.Flavor.Models.User;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * User profile, authentication entry, avatar upload, personal stats, and recipe management.
 */
public class ProfileFragment extends Fragment {

    private ImageView profileImage;
    private TextView userNameText;
    private TextView userEmailText;
    private TextView recipesCountText;
    private TextView likesCountText;
    private TextView foldersCountText;
    private RecyclerView userRecipesRecyclerView;
    private ProgressBar progressBar;
    private TextView emptyText;
    private TextView myRecipesTitle;

    private MaterialButton loginButton;
    private MaterialButton registerButton;
    private MaterialButton logoutButton;
    private ImageButton settingsButton;
    private View profileInfoContainer;
    private View authButtonsContainer;
    private LinearLayout rootElement;

    private FirebaseAuth auth;
    private DatabaseReference usersRef;
    private DatabaseReference recipesRef;
    private DatabaseReference savedRef;
    private DatabaseReference foldersRef;
    private StorageReference storageRef;
    private FirebaseUser currentUser;

    private ValueEventListener userRecipesListener;
    private String listeningRecipesUid;

    private RecipeAdapter userRecipesAdapter;
    private final List<Recipe> userRecipesList = new ArrayList<>();

    private ActivityResultLauncher<Intent> imagePickerLauncher;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        imagePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                        Uri imageUri = result.getData().getData();
                        uploadProfilePhoto(imageUri);
                    }
                });
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_profile, container, false);

        profileImage = view.findViewById(R.id.profile_image);
        userNameText = view.findViewById(R.id.user_name);
        userEmailText = view.findViewById(R.id.user_email);
        recipesCountText = view.findViewById(R.id.recipes_count);
        likesCountText = view.findViewById(R.id.likes_count);
        foldersCountText = view.findViewById(R.id.folders_count);
        userRecipesRecyclerView = view.findViewById(R.id.user_recipes_recycler);
        progressBar = view.findViewById(R.id.progressBar);
        emptyText = view.findViewById(R.id.emptyText);
        myRecipesTitle = view.findViewById(R.id.my_recipes_title);

        loginButton = view.findViewById(R.id.login_button);
        registerButton = view.findViewById(R.id.register_button);
        logoutButton = view.findViewById(R.id.logout_button);
        settingsButton = view.findViewById(R.id.profileSettingsButton);
        profileInfoContainer = view.findViewById(R.id.profile_info_container);
        rootElement = view.findViewById(R.id.root_element);
        authButtonsContainer = view.findViewById(R.id.auth_buttons_container);

        auth = FirebaseAuth.getInstance();
        FirebaseDatabase db = FirebaseDatabase.getInstance();
        usersRef = db.getReference("Users");
        recipesRef = db.getReference("Recipes");
        savedRef = db.getReference("SavedRecipes");
        foldersRef = db.getReference("UserFolders");
        storageRef = FirebaseStorage.getInstance().getReference("profile_photos");

        userRecipesRecyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
        userRecipesAdapter = new RecipeAdapter(
                userRecipesList,
                this::showEditRecipeDialog,
                (recipe, position, isLiked) -> {
                    if (currentUser != null) updateRecipeLike(recipe, position, isLiked);
                },
                (recipe, position) -> FolderManager.showSaveToFolderSheet(requireContext(), recipe, null)
        );
        userRecipesRecyclerView.setAdapter(userRecipesAdapter);

        profileImage.setOnClickListener(v -> {
            if (currentUser != null) pickImage();
        });
        settingsButton.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).openSettings();
            }
        });
        loginButton.setOnClickListener(v -> showLoginWindow());
        registerButton.setOnClickListener(v -> showRegisterWindow());
        logoutButton.setOnClickListener(v -> logout());

        checkAuthState();
        return view;
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded()) {
            checkAuthState();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (isAdded()) {
            checkAuthState();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        detachUserRecipesListener();
    }

    private void detachUserRecipesListener() {
        if (userRecipesListener != null && listeningRecipesUid != null) {
            recipesRef.orderByChild("userId").equalTo(listeningRecipesUid).removeEventListener(userRecipesListener);
        }
        userRecipesListener = null;
        listeningRecipesUid = null;
    }

    private void checkAuthState() {
        currentUser = auth.getCurrentUser();
        if (currentUser != null) {
            showProfileContent(true);
            loadUserData();
            loadUserRecipes();
            loadUserStatsCounts();
        } else {
            detachUserRecipesListener();
            showProfileContent(false);
        }
    }

    private void showProfileContent(boolean isAuthorized) {
        if (isAuthorized) {
            authButtonsContainer.setVisibility(View.GONE);
            profileInfoContainer.setVisibility(View.VISIBLE);
            userRecipesRecyclerView.setVisibility(View.VISIBLE);
            logoutButton.setVisibility(View.VISIBLE);
        } else {
            authButtonsContainer.setVisibility(View.VISIBLE);
            profileInfoContainer.setVisibility(View.GONE);
            userRecipesRecyclerView.setVisibility(View.GONE);
            myRecipesTitle.setVisibility(View.GONE);
            emptyText.setVisibility(View.GONE);
            logoutButton.setVisibility(View.GONE);
        }
    }

    private void loadUserData() {
        if (currentUser == null) return;
        String userId = currentUser.getUid();
        userEmailText.setText(currentUser.getEmail());

        usersRef.child(userId).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!isAdded() || getContext() == null) return;
                String nickname = snapshot.child("nickname").getValue(String.class);
                userNameText.setText(!TextUtils.isEmpty(nickname) ? nickname : getString(R.string.default_user));

                String photoUrl = snapshot.child("photoUrl").getValue(String.class);
                if (!TextUtils.isEmpty(photoUrl)) {
                    Glide.with(requireContext().getApplicationContext()).load(photoUrl).circleCrop()
                            .placeholder(R.drawable.profile_icon).into(profileImage);
                } else {
                    profileImage.setImageResource(R.drawable.profile_icon);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (isAdded()) userNameText.setText(R.string.default_user);
            }
        });
    }

    private void loadUserRecipes() {
        if (currentUser == null) return;
        String userId = currentUser.getUid();
        if (userId.equals(listeningRecipesUid) && userRecipesListener != null) {
            return;
        }
        detachUserRecipesListener();
        listeningRecipesUid = userId;
        showLoading(true);

        userRecipesListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!isAdded()) return;
                userRecipesList.clear();
                for (DataSnapshot ds : snapshot.getChildren()) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> map = (Map<String, Object>) ds.getValue();
                    if (map != null) {
                        Recipe recipe = new Recipe(map);
                        recipe.setId(ds.getKey());
                        userRecipesList.add(recipe);
                    }
                }
                Collections.sort(userRecipesList, (a, b) -> Long.compare(b.getTimestamp(), a.getTimestamp()));

                recipesCountText.setText(String.valueOf(userRecipesList.size()));
                userRecipesAdapter.updateRecipes(userRecipesList);
                showLoading(false);

                myRecipesTitle.setVisibility(View.VISIBLE);
                if (userRecipesList.isEmpty()) {
                    emptyText.setText(R.string.profile_empty_recipes);
                    showEmpty(true);
                } else {
                    showEmpty(false);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (!isAdded()) return;
                showLoading(false);
                showEmpty(true);
                emptyText.setText(getString(R.string.load_error, error.getMessage()));
            }
        };
        recipesRef.orderByChild("userId").equalTo(userId).addValueEventListener(userRecipesListener);
    }

    private void loadUserStatsCounts() {
        if (currentUser == null) return;
        String uid = currentUser.getUid();

        savedRef.child(uid).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (isAdded()) {
                    likesCountText.setText(String.valueOf(snapshot.getChildrenCount()));
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (isAdded()) likesCountText.setText("0");
            }
        });

        foldersRef.child(uid).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (isAdded()) {
                    foldersCountText.setText(String.valueOf(snapshot.getChildrenCount()));
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (isAdded()) foldersCountText.setText("0");
            }
        });
    }

    private void updateRecipeLike(Recipe recipe, int position, boolean isLiked) {
        if (currentUser == null) return;
        FolderManager.toggleSaveRecipe(requireContext(), recipe, isLiked, new FolderManager.OnSaveResultListener() {
            @Override
            public void onComplete(boolean isSaved) {
                if (isAdded()) loadUserStatsCounts();
            }

            @Override
            public void onFailure(String message) {
                if (!isAdded()) return;
                Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
                userRecipesAdapter.updateLikeStatus(position, !isLiked);
            }
        });
    }

    private void showEditRecipeDialog(Recipe recipe) {
        View dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.fragment_edit_recipe, null);
        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setView(dialogView)
                .create();

        TextInputEditText editTitle = dialogView.findViewById(R.id.editTitle);
        TextInputEditText editDescription = dialogView.findViewById(R.id.editDescription);
        AutoCompleteTextView editCategory = dialogView.findViewById(R.id.editCategory);
        TextInputEditText editCookingTime = dialogView.findViewById(R.id.editCookingTime);
        ChipGroup editDifficultyGroup = dialogView.findViewById(R.id.editDifficultyChipGroup);
        TextInputEditText editIngredients = dialogView.findViewById(R.id.editIngredients);
        TextInputEditText editInstructions = dialogView.findViewById(R.id.editInstructions);
        MaterialButton saveEditButton = dialogView.findViewById(R.id.saveEditButton);
        MaterialButton deleteButton = dialogView.findViewById(R.id.deleteButton);

        editTitle.setText(recipe.getTitle());
        editDescription.setText(recipe.getDescription());
        if (recipe.getCookingTimeMinutes() > 0) {
            editCookingTime.setText(String.valueOf(recipe.getCookingTimeMinutes()));
        }
        editIngredients.setText(recipe.getIngredients());
        editInstructions.setText(recipe.getInstructions());

        String diff = recipe.getDifficulty();
        if ("medium".equals(diff)) editDifficultyGroup.check(R.id.chipEditDiffMedium);
        else if ("hard".equals(diff)) editDifficultyGroup.check(R.id.chipEditDiffHard);
        else editDifficultyGroup.check(R.id.chipEditDiffEasy);

        String[] categoryIds = CategoryHelper.getSelectableCategoryIds();
        String[] displayNames = new String[categoryIds.length];
        String currentCatId = CategoryHelper.normalize(recipe.getCategoryId());
        int matchIdx = categoryIds.length - 1;
        for (int i = 0; i < categoryIds.length; i++) {
            displayNames[i] = CategoryHelper.getDisplayName(requireContext(), categoryIds[i]);
            if (categoryIds[i].equals(currentCatId)) {
                matchIdx = i;
            }
        }
        final String[] selectedCategoryId = {categoryIds[matchIdx]};
        ArrayAdapter<String> categoryAdapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                displayNames
        );
        editCategory.setAdapter(categoryAdapter);
        editCategory.setText(displayNames[matchIdx], false);
        editCategory.setOnItemClickListener((parent, v, position, id) ->
                selectedCategoryId[0] = categoryIds[position]);

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
        }
        dialog.show();
        WindowInsetsHelper.configureDialogForKeyboard(dialog);

        saveEditButton.setOnClickListener(v -> {
            String title = textOf(editTitle);
            String description = textOf(editDescription);
            String ingredients = textOf(editIngredients);
            String instructions = textOf(editInstructions);
            String timeStr = textOf(editCookingTime);

            if (title.isEmpty()) { editTitle.setError(getString(R.string.err_enter_title)); return; }
            if (description.isEmpty()) { editDescription.setError(getString(R.string.err_enter_desc)); return; }
            if (ingredients.isEmpty()) { editIngredients.setError(getString(R.string.err_enter_ingredients)); return; }
            if (instructions.isEmpty()) { editInstructions.setError(getString(R.string.err_enter_instructions)); return; }

            int timeMinutes = 0;
            if (!timeStr.isEmpty()) {
                try {
                    timeMinutes = Integer.parseInt(timeStr);
                } catch (NumberFormatException ignored) {}
            }

            int diffChipId = editDifficultyGroup.getCheckedChipId();
            String selectedDiff = "easy";
            if (diffChipId == R.id.chipEditDiffMedium) selectedDiff = "medium";
            else if (diffChipId == R.id.chipEditDiffHard) selectedDiff = "hard";

            Map<String, Object> updates = new HashMap<>();
            updates.put("title", title);
            updates.put("description", description);
            updates.put("ingredients", ingredients);
            updates.put("instructions", instructions);
            updates.put("categoryId", selectedCategoryId[0]);
            updates.put("cookingTimeMinutes", timeMinutes);
            updates.put("difficulty", selectedDiff);

            recipesRef.child(recipe.getId()).updateChildren(updates)
                    .addOnSuccessListener(aVoid -> {
                        if (!isAdded()) return;
                        Toast.makeText(getContext(), R.string.recipe_updated, Toast.LENGTH_SHORT).show();
                        dialog.dismiss();
                    })
                    .addOnFailureListener(e -> {
                        if (isAdded()) {
                            Toast.makeText(getContext(), getString(R.string.error_fmt, e.getMessage()), Toast.LENGTH_SHORT).show();
                        }
                    });
        });

        deleteButton.setOnClickListener(v -> new AlertDialog.Builder(requireContext())
                .setTitle(R.string.delete_recipe_title)
                .setMessage(getString(R.string.delete_recipe_confirm, recipe.getTitle()))
                .setPositiveButton(R.string.delete_button, (d, which) ->
                        recipesRef.child(recipe.getId()).removeValue()
                                .addOnSuccessListener(aVoid -> {
                                    if (!isAdded()) return;
                                    Toast.makeText(getContext(), R.string.recipe_deleted, Toast.LENGTH_SHORT).show();
                                    dialog.dismiss();
                                })
                                .addOnFailureListener(e -> {
                                    if (isAdded()) {
                                        Toast.makeText(getContext(), R.string.generic_error, Toast.LENGTH_SHORT).show();
                                    }
                                }))
                .setNegativeButton(R.string.cancel, null)
                .show());
    }

    private void pickImage() {
        Intent intent = new Intent(Intent.ACTION_PICK);
        intent.setType("image/*");
        imagePickerLauncher.launch(intent);
    }

    private void uploadProfilePhoto(Uri imageUri) {
        if (currentUser == null || imageUri == null) return;

        Toast.makeText(getContext(), R.string.uploading_photo, Toast.LENGTH_SHORT).show();
        StorageReference photoRef = storageRef.child(currentUser.getUid() + ".jpg");

        photoRef.putFile(imageUri)
                .addOnSuccessListener(taskSnapshot -> photoRef.getDownloadUrl().addOnSuccessListener(uri -> {
                    String photoUrl = uri.toString();
                    usersRef.child(currentUser.getUid()).child("photoUrl").setValue(photoUrl)
                            .addOnSuccessListener(aVoid -> {
                                if (!isAdded() || getContext() == null) return;
                                Glide.with(requireContext().getApplicationContext()).load(photoUrl).circleCrop()
                                        .placeholder(R.drawable.profile_icon).into(profileImage);
                                Toast.makeText(getContext(), R.string.photo_updated, Toast.LENGTH_SHORT).show();
                            });
                }))
                .addOnFailureListener(e -> {
                    if (isAdded()) {
                        Toast.makeText(getContext(), getString(R.string.photo_upload_error, e.getMessage()), Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void logout() {
        auth.signOut();
        currentUser = null;
        detachUserRecipesListener();
        showProfileContent(false);
        userRecipesList.clear();
        userRecipesAdapter.updateRecipes(userRecipesList);
        Toast.makeText(getContext(), R.string.logged_out, Toast.LENGTH_SHORT).show();
    }

    private void showLoading(boolean isLoading) {
        if (progressBar != null) progressBar.setVisibility(isLoading ? View.VISIBLE : View.GONE);
        if (userRecipesRecyclerView != null) userRecipesRecyclerView.setVisibility(isLoading ? View.GONE : View.VISIBLE);
    }

    private void showEmpty(boolean isEmpty) {
        if (emptyText != null) emptyText.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
    }

    private void showRegisterWindow() {
        View fragmentRegister = LayoutInflater.from(requireContext()).inflate(R.layout.fragment_register, null);
        AlertDialog alertDialog = new AlertDialog.Builder(requireContext())
                .setView(fragmentRegister)
                .create();

        TextInputEditText nickname = fragmentRegister.findViewById(R.id.nickname);
        TextInputEditText email = fragmentRegister.findViewById(R.id.email);
        TextInputEditText password = fragmentRegister.findViewById(R.id.password);
        TextInputEditText confirmPassword = fragmentRegister.findViewById(R.id.confirm_password);
        MaterialButton registerConfirm = fragmentRegister.findViewById(R.id.register_confirm);
        MaterialButton dismissReg = fragmentRegister.findViewById(R.id.dismiss_reg);
        TextView changeToLogin = fragmentRegister.findViewById(R.id.yes_account);

        if (alertDialog.getWindow() != null) {
            alertDialog.getWindow().setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
        }
        alertDialog.show();
        WindowInsetsHelper.configureDialogForKeyboard(alertDialog);

        changeToLogin.setOnClickListener(v -> {
            alertDialog.dismiss();
            showLoginWindow();
        });

        registerConfirm.setOnClickListener(v -> {
            String nickStr = textOf(nickname);
            String emailStr = textOf(email);
            String passStr = textOf(password);
            String confirmStr = textOf(confirmPassword);

            if (nickStr.isEmpty()) {
                Snackbar.make(rootElement, R.string.err_enter_nickname, Snackbar.LENGTH_SHORT).show();
                return;
            }
            if (emailStr.isEmpty()) {
                Snackbar.make(rootElement, R.string.err_enter_email, Snackbar.LENGTH_SHORT).show();
                return;
            }
            if (passStr.length() < 6) {
                Snackbar.make(rootElement, R.string.err_password_length, Snackbar.LENGTH_SHORT).show();
                return;
            }
            if (!confirmStr.equals(passStr)) {
                Snackbar.make(rootElement, R.string.err_password_mismatch, Snackbar.LENGTH_SHORT).show();
                return;
            }

            auth.createUserWithEmailAndPassword(emailStr, passStr)
                    .addOnSuccessListener(authResult -> {
                        User user = new User();
                        user.setNickname(nickStr);
                        user.setEmail(emailStr);
                        FirebaseUser newUser = auth.getCurrentUser();
                        if (newUser != null) {
                            usersRef.child(newUser.getUid()).setValue(user)
                                    .addOnSuccessListener(aVoid -> {
                                        if (!isAdded()) return;
                                        Snackbar.make(rootElement, R.string.account_created, Snackbar.LENGTH_SHORT).show();
                                        alertDialog.dismiss();
                                        checkAuthState();
                                    });
                        }
                    })
                    .addOnFailureListener(e -> {
                        if (isAdded()) {
                            Snackbar.make(rootElement, getString(R.string.error_fmt, e.getMessage()), Snackbar.LENGTH_SHORT).show();
                        }
                    });
        });

        dismissReg.setOnClickListener(v -> alertDialog.dismiss());
    }

    private void showLoginWindow() {
        View fragmentSignin = LayoutInflater.from(requireContext()).inflate(R.layout.fragment_signin, null);
        AlertDialog alertDialog = new AlertDialog.Builder(requireContext())
                .setView(fragmentSignin)
                .create();

        TextInputEditText email = fragmentSignin.findViewById(R.id.email);
        TextInputEditText password = fragmentSignin.findViewById(R.id.password);
        MaterialButton loginConfirm = fragmentSignin.findViewById(R.id.login_confirm);
        MaterialButton dismissSign = fragmentSignin.findViewById(R.id.dismiss_sign);
        TextView changeToRegister = fragmentSignin.findViewById(R.id.no_account);

        if (alertDialog.getWindow() != null) {
            alertDialog.getWindow().setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
        }
        alertDialog.show();
        WindowInsetsHelper.configureDialogForKeyboard(alertDialog);

        changeToRegister.setOnClickListener(v -> {
            alertDialog.dismiss();
            showRegisterWindow();
        });

        loginConfirm.setOnClickListener(v -> {
            String emailStr = textOf(email);
            String passStr = textOf(password);
            if (emailStr.isEmpty()) {
                Snackbar.make(rootElement, R.string.err_enter_email, Snackbar.LENGTH_SHORT).show();
                return;
            }
            if (passStr.isEmpty()) {
                Snackbar.make(rootElement, R.string.err_enter_password, Snackbar.LENGTH_SHORT).show();
                return;
            }
            auth.signInWithEmailAndPassword(emailStr, passStr)
                    .addOnSuccessListener(authResult -> {
                        if (!isAdded()) return;
                        Snackbar.make(rootElement, R.string.signed_in, Snackbar.LENGTH_SHORT).show();
                        alertDialog.dismiss();
                        checkAuthState();
                    })
                    .addOnFailureListener(e -> {
                        if (isAdded()) {
                            Snackbar.make(rootElement, getString(R.string.error_fmt, e.getMessage()), Snackbar.LENGTH_SHORT).show();
                        }
                    });
        });

        dismissSign.setOnClickListener(v -> alertDialog.dismiss());
    }

    private static String textOf(TextInputEditText editText) {
        return editText.getText() != null ? editText.getText().toString().trim() : "";
    }
}
