package com.example.Flavor;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.Flavor.Models.Recipe;
import com.example.Flavor.Models.RecipeFolder;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Organized saved recipes screen with custom folders, folder search, and sorting.
 */
public class SavedFragment extends Fragment {

    private enum SavedSort {
        NEWEST, TITLE_AZ, QUICKEST
    }

    private RecyclerView foldersRecyclerView;
    private RecyclerView recyclerView;
    private ProgressBar progressBar;
    private TextView emptyText;
    private MaterialButton createFolderButton;
    private MaterialButton savedSortButton;
    private TextInputEditText savedSearchInput;
    private View savedControlsBar;

    private FolderCardAdapter folderAdapter;
    private RecipeAdapter recipeAdapter;

    private final Set<String> savedRecipeIds = new HashSet<>();
    private final List<RecipeFolder> customFolders = new ArrayList<>();
    private final Map<String, Recipe> publicRecipesMap = new HashMap<>();
    private final Map<String, Recipe> customAiRecipesMap = new HashMap<>();

    private String searchQuery = "";
    private SavedSort currentSort = SavedSort.NEWEST;

    private FirebaseAuth auth;
    private DatabaseReference recipesRef;
    private DatabaseReference savedRef;
    private DatabaseReference foldersRef;
    private DatabaseReference customSavedRef;

    private ValueEventListener savedListener;
    private ValueEventListener foldersListener;
    private ValueEventListener publicRecipesListener;
    private ValueEventListener customSavedListener;
    private String listeningUid;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_saved, container, false);

        foldersRecyclerView = view.findViewById(R.id.foldersRecyclerView);
        recyclerView = view.findViewById(R.id.savedRecyclerView);
        progressBar = view.findViewById(R.id.progressBar);
        emptyText = view.findViewById(R.id.emptyText);
        createFolderButton = view.findViewById(R.id.createFolderButton);
        savedSortButton = view.findViewById(R.id.savedSortButton);
        savedSearchInput = view.findViewById(R.id.savedSearchInput);
        savedControlsBar = view.findViewById(R.id.savedControlsBar);

        auth = FirebaseAuth.getInstance();
        FirebaseDatabase db = FirebaseDatabase.getInstance();
        recipesRef = db.getReference("Recipes");
        savedRef = db.getReference("SavedRecipes");
        foldersRef = db.getReference("UserFolders");
        customSavedRef = db.getReference("UserCustomSavedRecipes");

        foldersRecyclerView.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        folderAdapter = new FolderCardAdapter(
                entry -> refreshDisplayedRecipes(),
                this::showFolderOptionsDialog
        );
        foldersRecyclerView.setAdapter(folderAdapter);

        recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
        recipeAdapter = new RecipeAdapter(
                new ArrayList<>(),
                this::openRecipeDetail,
                (recipe, pos, isLiked) -> {
                    if (!isLiked) {
                        FolderManager.toggleSaveRecipe(requireContext(), recipe, false, new FolderManager.OnSaveResultListener() {
                            @Override
                            public void onComplete(boolean savedNow) {
                                // Listener refreshes UI automatically
                            }

                            @Override
                            public void onFailure(String message) {
                                if (!isAdded()) return;
                                Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
                                recipeAdapter.updateLikeStatus(pos, true);
                            }
                        });
                    }
                },
                (recipe, pos) -> FolderManager.showSaveToFolderSheet(requireContext(), recipe, savedNow -> {
                    // Real-time Firebase listeners will update folders and recipes
                })
        );
        recyclerView.setAdapter(recipeAdapter);

        createFolderButton.setOnClickListener(v ->
                FolderManager.showCreateOrRenameFolderDialog(requireContext(), null, created ->
                        folderAdapter.setSelectedId(created.getId())));

        savedSortButton.setOnClickListener(v -> cycleSort());
        savedSearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim() : "";
                refreshDisplayedRecipes();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        attachUserListeners();
        return view;
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded()) {
            attachUserListeners();
            if (recipeAdapter != null) recipeAdapter.notifyDataSetChanged();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        attachUserListeners();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        detachAllListeners();
    }

    public void onPreferencesUpdated() {
        if (recipeAdapter != null) recipeAdapter.notifyDataSetChanged();
    }

    private void cycleSort() {
        if (currentSort == SavedSort.NEWEST) {
            currentSort = SavedSort.TITLE_AZ;
            savedSortButton.setText(R.string.sort_title_az);
        } else if (currentSort == SavedSort.TITLE_AZ) {
            currentSort = SavedSort.QUICKEST;
            savedSortButton.setText(R.string.sort_quickest);
        } else {
            currentSort = SavedSort.NEWEST;
            savedSortButton.setText(R.string.sort_newest);
        }
        refreshDisplayedRecipes();
    }

    private void attachUserListeners() {
        FirebaseUser user = auth != null ? auth.getCurrentUser() : null;
        String uid = user != null ? user.getUid() : null;

        if (uid == null) {
            detachAllListeners();
            savedRecipeIds.clear();
            customFolders.clear();
            foldersRecyclerView.setVisibility(View.GONE);
            savedControlsBar.setVisibility(View.GONE);
            createFolderButton.setVisibility(View.GONE);
            recipeAdapter.updateRecipes(new ArrayList<>());
            showLoading(false);
            emptyText.setText(R.string.saved_empty_auth);
            emptyText.setVisibility(View.VISIBLE);
            return;
        }

        foldersRecyclerView.setVisibility(View.VISIBLE);
        savedControlsBar.setVisibility(View.VISIBLE);
        createFolderButton.setVisibility(View.VISIBLE);

        if (uid.equals(listeningUid) && savedListener != null) {
            return;
        }
        detachAllListeners();
        listeningUid = uid;
        showLoading(true);

        savedListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!isAdded()) return;
                savedRecipeIds.clear();
                for (DataSnapshot ds : snapshot.getChildren()) {
                    if (ds.getKey() != null) savedRecipeIds.add(ds.getKey());
                }
                showLoading(false);
                rebuildFoldersAndList();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (isAdded()) showLoading(false);
            }
        };
        savedRef.child(uid).addValueEventListener(savedListener);

        foldersListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!isAdded()) return;
                customFolders.clear();
                for (DataSnapshot ds : snapshot.getChildren()) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> map = (Map<String, Object>) ds.getValue();
                    if (map != null) {
                        RecipeFolder folder = new RecipeFolder(map);
                        folder.setId(ds.getKey());
                        customFolders.add(folder);
                    }
                }
                Collections.sort(customFolders, (a, b) -> Long.compare(a.getCreatedAt(), b.getCreatedAt()));
                rebuildFoldersAndList();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {}
        };
        foldersRef.child(uid).addValueEventListener(foldersListener);

        customSavedListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!isAdded()) return;
                customAiRecipesMap.clear();
                for (DataSnapshot ds : snapshot.getChildren()) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> map = (Map<String, Object>) ds.getValue();
                    if (map != null) {
                        Recipe r = new Recipe(map);
                        r.setId(ds.getKey());
                        r.setSaved(true);
                        customAiRecipesMap.put(r.getId(), r);
                    }
                }
                rebuildFoldersAndList();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {}
        };
        customSavedRef.child(uid).addValueEventListener(customSavedListener);

        publicRecipesListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!isAdded()) return;
                publicRecipesMap.clear();
                for (DataSnapshot ds : snapshot.getChildren()) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> map = (Map<String, Object>) ds.getValue();
                    if (map != null) {
                        Recipe r = new Recipe(map);
                        r.setId(ds.getKey());
                        publicRecipesMap.put(r.getId(), r);
                    }
                }
                showLoading(false);
                rebuildFoldersAndList();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (isAdded()) showLoading(false);
            }
        };
        recipesRef.addValueEventListener(publicRecipesListener);
    }

    private void detachAllListeners() {
        if (listeningUid != null) {
            if (savedListener != null) savedRef.child(listeningUid).removeEventListener(savedListener);
            if (foldersListener != null) foldersRef.child(listeningUid).removeEventListener(foldersListener);
            if (customSavedListener != null) customSavedRef.child(listeningUid).removeEventListener(customSavedListener);
        }
        if (publicRecipesListener != null) {
            recipesRef.removeEventListener(publicRecipesListener);
        }
        savedListener = null;
        foldersListener = null;
        customSavedListener = null;
        publicRecipesListener = null;
        listeningUid = null;
    }

    private List<Recipe> resolveAllSavedRecipes() {
        List<Recipe> result = new ArrayList<>();
        for (String id : savedRecipeIds) {
            Recipe r = publicRecipesMap.get(id);
            if (r == null) r = customAiRecipesMap.get(id);
            if (r != null) {
                r.setSaved(true);
                result.add(r);
            }
        }
        return result;
    }

    private void rebuildFoldersAndList() {
        if (!isAdded() || getContext() == null) return;

        List<Recipe> allSaved = resolveAllSavedRecipes();
        Set<String> assignedToAnyFolder = new HashSet<>();
        for (RecipeFolder folder : customFolders) {
            for (String recipeId : folder.getRecipeIds().keySet()) {
                if (savedRecipeIds.contains(recipeId)) {
                    assignedToAnyFolder.add(recipeId);
                }
            }
        }

        int uncategorizedCount = 0;
        for (Recipe r : allSaved) {
            if (!assignedToAnyFolder.contains(r.getId())) {
                uncategorizedCount++;
            }
        }

        List<FolderCardAdapter.FolderEntry> entries = new ArrayList<>();
        entries.add(new FolderCardAdapter.FolderEntry(
                FolderCardAdapter.ID_ALL, "❤️",
                getString(R.string.folder_all_saved), allSaved.size(), null));
        entries.add(new FolderCardAdapter.FolderEntry(
                FolderCardAdapter.ID_UNCATEGORIZED, "📥",
                getString(R.string.folder_uncategorized), uncategorizedCount, null));

        boolean selectedStillExists = FolderCardAdapter.ID_ALL.equals(folderAdapter.getSelectedId())
                || FolderCardAdapter.ID_UNCATEGORIZED.equals(folderAdapter.getSelectedId());

        for (RecipeFolder folder : customFolders) {
            int count = 0;
            for (Recipe r : allSaved) {
                if (folder.containsRecipe(r.getId())) count++;
            }
            entries.add(new FolderCardAdapter.FolderEntry(
                    folder.getId(), folder.getEmoji(), folder.getName(), count, folder));
            if (folder.getId().equals(folderAdapter.getSelectedId())) {
                selectedStillExists = true;
            }
        }

        if (!selectedStillExists) {
            folderAdapter.setSelectedId(FolderCardAdapter.ID_ALL);
        }
        folderAdapter.updateEntries(entries);
        refreshDisplayedRecipes();
    }

    private void refreshDisplayedRecipes() {
        if (!isAdded()) return;
        List<Recipe> allSaved = resolveAllSavedRecipes();
        String selectedFolderId = folderAdapter.getSelectedId();

        Set<String> assignedToAnyFolder = new HashSet<>();
        RecipeFolder activeCustomFolder = null;
        for (RecipeFolder f : customFolders) {
            if (f.getId().equals(selectedFolderId)) activeCustomFolder = f;
            for (String id : f.getRecipeIds().keySet()) {
                if (savedRecipeIds.contains(id)) assignedToAnyFolder.add(id);
            }
        }

        List<Recipe> filtered = new ArrayList<>();
        String q = searchQuery.toLowerCase(Locale.getDefault());

        for (Recipe r : allSaved) {
            boolean matchesFolder;
            if (FolderCardAdapter.ID_ALL.equals(selectedFolderId)) {
                matchesFolder = true;
            } else if (FolderCardAdapter.ID_UNCATEGORIZED.equals(selectedFolderId)) {
                matchesFolder = !assignedToAnyFolder.contains(r.getId());
            } else if (activeCustomFolder != null) {
                matchesFolder = activeCustomFolder.containsRecipe(r.getId());
            } else {
                matchesFolder = true;
            }
            if (!matchesFolder) continue;

            if (!q.isEmpty()) {
                String title = r.getTitle() != null ? r.getTitle().toLowerCase(Locale.getDefault()) : "";
                String ing = r.getIngredients() != null ? r.getIngredients().toLowerCase(Locale.getDefault()) : "";
                if (!title.contains(q) && !ing.contains(q)) continue;
            }
            filtered.add(r);
        }

        if (currentSort == SavedSort.TITLE_AZ) {
            Collections.sort(filtered, (a, b) -> {
                String tA = a.getTitle() != null ? a.getTitle() : "";
                String tB = b.getTitle() != null ? b.getTitle() : "";
                return tA.compareToIgnoreCase(tB);
            });
        } else if (currentSort == SavedSort.QUICKEST) {
            Collections.sort(filtered, (a, b) -> {
                int tA = a.getCookingTimeMinutes();
                int tB = b.getCookingTimeMinutes();
                if (tA > 0 && tB > 0) return Integer.compare(tA, tB);
                if (tA > 0) return -1;
                if (tB > 0) return 1;
                return Long.compare(b.getTimestamp(), a.getTimestamp());
            });
        } else {
            Collections.sort(filtered, (a, b) -> Long.compare(b.getTimestamp(), a.getTimestamp()));
        }

        recipeAdapter.updateRecipes(filtered);
        emptyText.setText(R.string.saved_empty_folder);
        emptyText.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void showFolderOptionsDialog(RecipeFolder folder) {
        String[] options = {
                getString(R.string.rename_folder_option),
                getString(R.string.delete_folder_option)
        };
        new AlertDialog.Builder(requireContext())
                .setTitle(folder.getEmoji() + " " + folder.getName())
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        FolderManager.showCreateOrRenameFolderDialog(requireContext(), folder, null);
                    } else if (which == 1) {
                        FolderManager.deleteFolder(requireContext(), folder, () -> {
                            if (folder.getId().equals(folderAdapter.getSelectedId())) {
                                folderAdapter.setSelectedId(FolderCardAdapter.ID_ALL);
                            }
                        });
                    }
                })
                .show();
    }

    private void openRecipeDetail(Recipe recipe) {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).openRecipeDetail(recipe);
        }
    }

    private void showLoading(boolean isLoading) {
        if (progressBar != null) progressBar.setVisibility(isLoading ? View.VISIBLE : View.GONE);
        if (recyclerView != null) recyclerView.setVisibility(isLoading ? View.GONE : View.VISIBLE);
    }
}
