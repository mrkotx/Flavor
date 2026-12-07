package com.example.Flavor;

import android.content.Context;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.example.Flavor.Models.Recipe;
import com.example.Flavor.Models.RecipeFolder;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.MutableData;
import com.google.firebase.database.Transaction;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Manages saving/unsaving recipes, syncing AI recipe snapshots, and organizing custom folders.
 */
public final class FolderManager {

    private static final String[] FOLDER_EMOJIS = {
            "📁", "🍳", "🥗", "🍝", "🍰", "⚡", "🔥", "❤️", "🌿", "🍲"
    };

    public interface OnSaveResultListener {
        void onComplete(boolean isSaved);
        void onFailure(String message);
    }

    public interface OnFoldersUpdatedListener {
        void onUpdated(boolean isSaved);
    }

    public interface OnFolderSavedListener {
        void onFolderSaved(RecipeFolder folder);
    }

    private FolderManager() {}

    public static void toggleSaveRecipe(Context context, Recipe recipe, boolean save,
                                        @Nullable OnSaveResultListener listener) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            if (listener != null) {
                listener.onFailure(context.getString(R.string.login_to_save));
            }
            return;
        }
        if (recipe == null || TextUtils.isEmpty(recipe.getId())) {
            if (listener != null) {
                listener.onFailure(context.getString(R.string.generic_error));
            }
            return;
        }

        String uid = user.getUid();
        String recipeId = recipe.getId();
        DatabaseReference db = FirebaseDatabase.getInstance().getReference();
        DatabaseReference savedItemRef = db.child("SavedRecipes").child(uid).child(recipeId);

        if (save) {
            savedItemRef.setValue(true)
                    .addOnSuccessListener(unused -> {
                        if (recipe.isAiGenerated()) {
                            db.child("UserCustomSavedRecipes").child(uid).child(recipeId)
                                    .setValue(recipe.toMap());
                        } else {
                            adjustRecipeLikesCount(recipeId, +1);
                        }
                        if (listener != null) listener.onComplete(true);
                    })
                    .addOnFailureListener(e -> {
                        if (listener != null) listener.onFailure(e.getMessage());
                    });
        } else {
            savedItemRef.removeValue()
                    .addOnSuccessListener(unused -> {
                        if (recipe.isAiGenerated()) {
                            db.child("UserCustomSavedRecipes").child(uid).child(recipeId).removeValue();
                        } else {
                            adjustRecipeLikesCount(recipeId, -1);
                        }
                        // Also remove recipe from any custom folders so Saved & folders stay consistent
                        db.child("UserFolders").child(uid)
                                .addListenerForSingleValueEvent(new ValueEventListener() {
                                    @Override
                                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                                        for (DataSnapshot folderSnap : snapshot.getChildren()) {
                                            if (folderSnap.child("recipeIds").hasChild(recipeId)) {
                                                folderSnap.getRef().child("recipeIds").child(recipeId).removeValue();
                                            }
                                        }
                                    }

                                    @Override
                                    public void onCancelled(@NonNull DatabaseError error) {}
                                });
                        if (listener != null) listener.onComplete(false);
                    })
                    .addOnFailureListener(e -> {
                        if (listener != null) listener.onFailure(e.getMessage());
                    });
        }
    }

    public static void adjustRecipeLikesCount(String recipeId, int delta) {
        if (TextUtils.isEmpty(recipeId) || delta == 0) return;
        DatabaseReference likesRef = FirebaseDatabase.getInstance()
                .getReference("Recipes").child(recipeId).child("likesCount");
        likesRef.runTransaction(new Transaction.Handler() {
            @NonNull
            @Override
            public Transaction.Result doTransaction(@NonNull MutableData currentData) {
                Long current = currentData.getValue(Long.class);
                long next = (current == null ? 0L : current) + delta;
                currentData.setValue(Math.max(0L, next));
                return Transaction.success(currentData);
            }

            @Override
            public void onComplete(@Nullable DatabaseError error, boolean committed, @Nullable DataSnapshot currentData) {}
        });
    }

    public static void showSaveToFolderSheet(Context context, Recipe recipe,
                                             @Nullable OnFoldersUpdatedListener listener) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            Toast.makeText(context, R.string.login_to_save, Toast.LENGTH_SHORT).show();
            return;
        }
        if (recipe == null || TextUtils.isEmpty(recipe.getId())) return;

        BottomSheetDialog sheet = new BottomSheetDialog(context);
        View sheetView = LayoutInflater.from(context).inflate(R.layout.dialog_save_to_folder, null);
        sheet.setContentView(sheetView);

        TextView recipeTitleView = sheetView.findViewById(R.id.folderSheetRecipeTitle);
        MaterialCheckBox checkboxAllSaved = sheetView.findViewById(R.id.checkboxAllSaved);
        ProgressBar progress = sheetView.findViewById(R.id.folderSheetProgress);
        LinearLayout foldersCheckList = sheetView.findViewById(R.id.foldersCheckList);
        MaterialButton createFolderBtn = sheetView.findViewById(R.id.createFolderInlineButton);
        MaterialButton applyBtn = sheetView.findViewById(R.id.applyFoldersButton);

        recipeTitleView.setText(recipe.getTitle());
        checkboxAllSaved.setChecked(recipe.isSaved());

        String uid = user.getUid();
        DatabaseReference db = FirebaseDatabase.getInstance().getReference();

        List<RecipeFolder> folderList = new ArrayList<>();
        Map<String, MaterialCheckBox> folderCheckBoxes = new HashMap<>();
        final boolean[] wasInitiallySaved = {recipe.isSaved()};

        progress.setVisibility(View.VISIBLE);

        // Load saved status & user folders
        db.child("SavedRecipes").child(uid).child(recipe.getId())
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot savedSnap) {
                        wasInitiallySaved[0] = savedSnap.exists();
                        checkboxAllSaved.setChecked(savedSnap.exists() || !recipe.isSaved());
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {}
                });

        db.child("UserFolders").child(uid)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        progress.setVisibility(View.GONE);
                        folderList.clear();
                        folderCheckBoxes.clear();
                        foldersCheckList.removeAllViews();

                        for (DataSnapshot ds : snapshot.getChildren()) {
                            @SuppressWarnings("unchecked")
                            Map<String, Object> map = (Map<String, Object>) ds.getValue();
                            if (map != null) {
                                RecipeFolder folder = new RecipeFolder(map);
                                folder.setId(ds.getKey());
                                folderList.add(folder);
                                addFolderCheckbox(context, foldersCheckList, folder, recipe.getId(),
                                        folder.containsRecipe(recipe.getId()), folderCheckBoxes, checkboxAllSaved);
                            }
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        progress.setVisibility(View.GONE);
                    }
                });

        createFolderBtn.setOnClickListener(v -> showCreateOrRenameFolderDialog(context, null, newFolder -> {
            folderList.add(newFolder);
            addFolderCheckbox(context, foldersCheckList, newFolder, recipe.getId(),
                    true, folderCheckBoxes, checkboxAllSaved);
            checkboxAllSaved.setChecked(true);
        }));

        applyBtn.setOnClickListener(v -> {
            boolean anyFolderChecked = false;
            for (RecipeFolder folder : folderList) {
                MaterialCheckBox cb = folderCheckBoxes.get(folder.getId());
                if (cb != null && cb.isChecked()) {
                    anyFolderChecked = true;
                    break;
                }
            }

            boolean shouldBeSaved = anyFolderChecked || checkboxAllSaved.isChecked();
            String recipeId = recipe.getId();

            // Update each custom folder membership
            for (RecipeFolder folder : folderList) {
                MaterialCheckBox cb = folderCheckBoxes.get(folder.getId());
                if (cb == null) continue;
                boolean checked = cb.isChecked();
                DatabaseReference folderRecipeRef = db.child("UserFolders")
                        .child(uid).child(folder.getId()).child("recipeIds").child(recipeId);
                if (checked) {
                    folderRecipeRef.setValue(true);
                } else {
                    folderRecipeRef.removeValue();
                }
            }

            if (shouldBeSaved) {
                db.child("SavedRecipes").child(uid).child(recipeId).setValue(true);
                if (recipe.isAiGenerated()) {
                    db.child("UserCustomSavedRecipes").child(uid).child(recipeId).setValue(recipe.toMap());
                } else if (!wasInitiallySaved[0]) {
                    adjustRecipeLikesCount(recipeId, +1);
                }
            } else {
                db.child("SavedRecipes").child(uid).child(recipeId).removeValue();
                if (recipe.isAiGenerated()) {
                    db.child("UserCustomSavedRecipes").child(uid).child(recipeId).removeValue();
                } else if (wasInitiallySaved[0]) {
                    adjustRecipeLikesCount(recipeId, -1);
                }
            }

            recipe.setSaved(shouldBeSaved);
            Toast.makeText(context, R.string.folders_updated, Toast.LENGTH_SHORT).show();
            sheet.dismiss();
            if (listener != null) {
                listener.onUpdated(shouldBeSaved);
            }
        });

        sheet.show();
        WindowInsetsHelper.configureBottomSheet(sheet, sheetView);
    }

    private static void addFolderCheckbox(Context context,
                                          LinearLayout container,
                                          RecipeFolder folder,
                                          String recipeId,
                                          boolean checked,
                                          Map<String, MaterialCheckBox> map,
                                          MaterialCheckBox allSavedCheckbox) {
        MaterialCheckBox cb = new MaterialCheckBox(context);
        cb.setText(folder.getEmoji() + "  " + folder.getName() + " (" + folder.getRecipeCount() + ")");
        cb.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        cb.setTextSize(15f);
        cb.setButtonTintList(ContextCompat.getColorStateList(context, R.color.active_button));
        cb.setChecked(checked);
        cb.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked && !allSavedCheckbox.isChecked()) {
                allSavedCheckbox.setChecked(true);
            }
        });
        container.addView(cb);
        map.put(folder.getId(), cb);
    }

    public static void showCreateOrRenameFolderDialog(Context context,
                                                    @Nullable RecipeFolder existingFolder,
                                                    @Nullable OnFolderSavedListener listener) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            Toast.makeText(context, R.string.login_to_save, Toast.LENGTH_SHORT).show();
            return;
        }

        View dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_create_folder, null);
        TextView titleView = dialogView.findViewById(R.id.createFolderDialogTitle);
        TextInputEditText nameInput = dialogView.findViewById(R.id.folderNameInput);
        ChipGroup emojiGroup = dialogView.findViewById(R.id.emojiChipGroup);

        boolean isEdit = existingFolder != null;
        titleView.setText(isEdit ? R.string.rename_folder_title : R.string.create_folder_title);
        if (isEdit) {
            nameInput.setText(existingFolder.getName());
        }

        String initialEmoji = isEdit ? existingFolder.getEmoji() : FOLDER_EMOJIS[0];
        final String[] selectedEmoji = {initialEmoji};

        for (String emoji : FOLDER_EMOJIS) {
            Chip chip = new Chip(context);
            chip.setText(emoji);
            chip.setCheckable(true);
            chip.setClickable(true);
            chip.setCheckedIconVisible(false);
            chip.setChipBackgroundColorResource(R.color.surface_soft);
            chip.setTextSize(18f);
            if (emoji.equals(initialEmoji)) {
                chip.setChecked(true);
            }
            chip.setOnCheckedChangeListener((btn, isChecked) -> {
                if (isChecked) {
                    selectedEmoji[0] = emoji;
                    chip.setChipBackgroundColorResource(R.color.active_button);
                } else {
                    chip.setChipBackgroundColorResource(R.color.surface_soft);
                }
            });
            if (chip.isChecked()) {
                chip.setChipBackgroundColorResource(R.color.active_button);
            }
            emojiGroup.addView(chip);
        }

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setView(dialogView)
                .setPositiveButton(isEdit ? R.string.save_button : R.string.create_action, null)
                .setNegativeButton(R.string.cancel, null)
                .create();

        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String name = nameInput.getText() != null ? nameInput.getText().toString().trim() : "";
                if (name.isEmpty()) {
                    nameInput.setError(context.getString(R.string.err_folder_name));
                    nameInput.requestFocus();
                    return;
                }

                DatabaseReference foldersRef = FirebaseDatabase.getInstance()
                        .getReference("UserFolders").child(user.getUid());

                if (isEdit) {
                    Map<String, Object> updates = new HashMap<>();
                    updates.put("name", name);
                    updates.put("emoji", selectedEmoji[0]);
                    foldersRef.child(existingFolder.getId()).updateChildren(updates)
                            .addOnSuccessListener(unused -> {
                                existingFolder.setName(name);
                                existingFolder.setEmoji(selectedEmoji[0]);
                                Toast.makeText(context, R.string.folder_renamed, Toast.LENGTH_SHORT).show();
                                dialog.dismiss();
                                if (listener != null) listener.onFolderSaved(existingFolder);
                            });
                } else {
                    String folderId = foldersRef.push().getKey();
                    if (folderId == null) return;
                    RecipeFolder folder = new RecipeFolder(folderId, name, selectedEmoji[0]);
                    foldersRef.child(folderId).setValue(folder.toMap())
                            .addOnSuccessListener(unused -> {
                                Toast.makeText(context, R.string.folder_created, Toast.LENGTH_SHORT).show();
                                dialog.dismiss();
                                if (listener != null) listener.onFolderSaved(folder);
                            });
                }
            });
        });

        dialog.show();
        WindowInsetsHelper.configureDialogForKeyboard(dialog);
    }

    public static void deleteFolder(Context context, RecipeFolder folder, @Nullable Runnable onDeleted) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || folder == null || TextUtils.isEmpty(folder.getId())) return;

        new AlertDialog.Builder(context)
                .setTitle(R.string.delete_folder_title)
                .setMessage(context.getString(R.string.delete_folder_message, folder.getName()))
                .setPositiveButton(R.string.delete_button, (d, w) -> {
                    FirebaseDatabase.getInstance().getReference("UserFolders")
                            .child(user.getUid()).child(folder.getId()).removeValue()
                            .addOnSuccessListener(unused -> {
                                Toast.makeText(context, R.string.folder_deleted, Toast.LENGTH_SHORT).show();
                                if (onDeleted != null) onDeleted.run();
                            });
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
