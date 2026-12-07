package com.example.Flavor;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import androidx.transition.TransitionManager;

import com.example.Flavor.Models.Recipe;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.snackbar.Snackbar;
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
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Unified Feed screen combining live search, category chips, and detailed multi-criteria sort & filters.
 */
public class FeedFragment extends Fragment {

    public enum SortOption {
        NEWEST, OLDEST, POPULAR, MOST_COMMENTED, QUICKEST, FEWEST_INGREDIENTS, TITLE_AZ
    }

    public enum SearchScope {
        ALL, TITLE, INGREDIENTS
    }

    private ViewGroup rootLayout;
    private TextInputEditText searchInput;
    private MaterialButton filterSortButton;
    private ImageButton settingsButton;
    private ChipGroup categoriesChipGroup;
    private HorizontalScrollView activeFiltersScroll;
    private ChipGroup activeFiltersChipGroup;
    private SwipeRefreshLayout swipeRefresh;
    private RecyclerView recyclerView;
    private ProgressBar progressBar;
    private LinearLayout emptyContainer;
    private MaterialButton emptyResetFiltersButton;

    private RecipeAdapter adapter;
    private final List<Recipe> allRecipes = new ArrayList<>();
    private final Set<String> savedRecipeIds = new HashSet<>();
    private final Map<String, String> userNicknames = new HashMap<>();

    // Filter & sort state
    private String selectedCategory = CategoryHelper.CAT_ALL;
    private String searchQuery = "";
    private SortOption sortOption = SortOption.NEWEST;
    private SearchScope searchScope = SearchScope.ALL;
    private int maxCookingTime = 0; // 0 = any
    private String difficultyFilter = ""; // "" = any
    private boolean onlySaved = false;
    private boolean maxFiveIngredients = false;
    private boolean hasPlayedInitialLayoutAnim = false;

    private FirebaseAuth auth;
    private DatabaseReference recipesRef;
    private DatabaseReference savedRef;
    private DatabaseReference usersRef;
    private ValueEventListener recipesListener;
    private ValueEventListener savedListener;
    private String listeningUid;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_feed, container, false);

        rootLayout = view.findViewById(R.id.feedRootLayout);
        searchInput = view.findViewById(R.id.feedSearchInput);
        filterSortButton = view.findViewById(R.id.filterSortButton);
        settingsButton = view.findViewById(R.id.feedSettingsButton);
        categoriesChipGroup = view.findViewById(R.id.categoriesChipGroup);
        activeFiltersScroll = view.findViewById(R.id.activeFiltersScroll);
        activeFiltersChipGroup = view.findViewById(R.id.activeFiltersChipGroup);
        swipeRefresh = view.findViewById(R.id.swipeRefresh);
        recyclerView = view.findViewById(R.id.feedRecyclerView);
        progressBar = view.findViewById(R.id.progressBar);
        emptyContainer = view.findViewById(R.id.emptyContainer);
        emptyResetFiltersButton = view.findViewById(R.id.emptyResetFiltersButton);

        recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));

        auth = FirebaseAuth.getInstance();
        recipesRef = FirebaseDatabase.getInstance().getReference("Recipes");
        savedRef = FirebaseDatabase.getInstance().getReference("SavedRecipes");
        usersRef = FirebaseDatabase.getInstance().getReference("Users");

        adapter = new RecipeAdapter(new ArrayList<>(),
                this::openRecipeDetail,
                this::handleLikeToggle,
                (recipe, pos) -> FolderManager.showSaveToFolderSheet(requireContext(), recipe, isSaved -> {
                    recipe.setSaved(isSaved);
                    adapter.notifyItemChanged(pos);
                })
        );
        recyclerView.setAdapter(adapter);

        setupCategoryChips();
        setupSearchAndButtons();
        loadUserNicknames();
        attachSavedListener();
        loadRecipes();

        return view;
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded()) {
            attachSavedListener();
            if (adapter != null) adapter.notifyDataSetChanged();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        attachSavedListener();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (recipesListener != null) {
            recipesRef.removeEventListener(recipesListener);
            recipesListener = null;
        }
        if (savedListener != null && listeningUid != null) {
            savedRef.child(listeningUid).removeEventListener(savedListener);
            savedListener = null;
            listeningUid = null;
        }
    }

    public void onPreferencesUpdated() {
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
    }

    private void setupSearchAndButtons() {
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim() : "";
                applyFiltersAndSort();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        filterSortButton.setOnClickListener(v -> showFilterSortSheet());
        settingsButton.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).openSettings();
            }
        });
        emptyResetFiltersButton.setOnClickListener(v -> resetAllFilters());

        swipeRefresh.setColorSchemeColors(ContextCompat.getColor(requireContext(), R.color.active_button));
        swipeRefresh.setOnRefreshListener(this::loadRecipes);
    }

    private void setupCategoryChips() {
        categoriesChipGroup.removeAllViews();
        for (String catId : CategoryHelper.getFilterCategoryIds()) {
            Chip chip = new Chip(requireContext());
            chip.setText(CategoryHelper.getDisplayName(requireContext(), catId));
            chip.setTag(catId);
            chip.setCheckable(true);
            chip.setCheckedIconVisible(false);
            chip.setChipCornerRadius(32f);
            chip.setChipStrokeWidth(1f);
            chip.setChipStrokeColorResource(R.color.border_medium);

            boolean isSelected = catId.equals(selectedCategory);
            chip.setChecked(isSelected);
            styleCategoryChip(chip, isSelected);

            chip.setOnCheckedChangeListener((buttonView, isChecked) -> {
                styleCategoryChip(chip, isChecked);
                if (isChecked) {
                    selectedCategory = catId;
                    applyFiltersAndSort();
                }
            });
            categoriesChipGroup.addView(chip);
        }
    }

    private void styleCategoryChip(Chip chip, boolean selected) {
        if (getContext() == null) return;
        chip.setChipBackgroundColorResource(selected ? R.color.active_button : R.color.surface);
        chip.setTextColor(ContextCompat.getColor(requireContext(),
                selected ? R.color.white : R.color.text_primary));
    }

    private void loadUserNicknames() {
        usersRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                userNicknames.clear();
                for (DataSnapshot ds : snapshot.getChildren()) {
                    String nick = ds.child("nickname").getValue(String.class);
                    if (!TextUtils.isEmpty(nick) && ds.getKey() != null) {
                        userNicknames.put(ds.getKey(), nick.toLowerCase(Locale.getDefault()));
                    }
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {}
        });
    }

    private void attachSavedListener() {
        FirebaseUser user = auth != null ? auth.getCurrentUser() : null;
        String currentUid = user != null ? user.getUid() : null;

        if (TextUtils.equals(currentUid, listeningUid) && savedListener != null) {
            return;
        }
        if (savedListener != null && listeningUid != null) {
            savedRef.child(listeningUid).removeEventListener(savedListener);
            savedListener = null;
        }

        listeningUid = currentUid;
        if (currentUid == null) {
            savedRecipeIds.clear();
            syncSavedFlags();
            applyFiltersAndSort();
            return;
        }

        savedListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                savedRecipeIds.clear();
                for (DataSnapshot ds : snapshot.getChildren()) {
                    if (ds.getKey() != null) savedRecipeIds.add(ds.getKey());
                }
                syncSavedFlags();
                applyFiltersAndSort();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {}
        };
        savedRef.child(currentUid).addValueEventListener(savedListener);
    }

    public void loadRecipes() {
        if (!isAdded()) return;
        if (allRecipes.isEmpty()) showLoading(true);

        if (recipesListener != null) {
            recipesRef.removeEventListener(recipesListener);
        }

        recipesListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!isAdded()) return;
                allRecipes.clear();
                for (DataSnapshot ds : snapshot.getChildren()) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> map = (Map<String, Object>) ds.getValue();
                    if (map != null) {
                        Recipe recipe = new Recipe(map);
                        recipe.setId(ds.getKey());
                        recipe.setSaved(savedRecipeIds.contains(recipe.getId()));
                        allRecipes.add(recipe);
                    }
                }
                showLoading(false);
                swipeRefresh.setRefreshing(false);
                applyFiltersAndSort();

                if (!hasPlayedInitialLayoutAnim && !allRecipes.isEmpty()) {
                    hasPlayedInitialLayoutAnim = true;
                    AnimationHelper.runLayoutAnimation(recyclerView);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (!isAdded()) return;
                showLoading(false);
                swipeRefresh.setRefreshing(false);
                Toast.makeText(getContext(), getString(R.string.load_error, error.getMessage()), Toast.LENGTH_SHORT).show();
            }
        };
        recipesRef.addValueEventListener(recipesListener);
    }

    private void syncSavedFlags() {
        for (Recipe r : allRecipes) {
            r.setSaved(r.getId() != null && savedRecipeIds.contains(r.getId()));
        }
    }

    private void handleLikeToggle(Recipe recipe, int position, boolean isLiked) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            Toast.makeText(getContext(), R.string.login_to_save, Toast.LENGTH_SHORT).show();
            adapter.updateLikeStatus(position, false);
            return;
        }

        FolderManager.toggleSaveRecipe(requireContext(), recipe, isLiked, new FolderManager.OnSaveResultListener() {
            @Override
            public void onComplete(boolean savedNow) {
                if (!isAdded()) return;
                if (savedNow) {
                    Snackbar.make(rootLayout, R.string.saved_to_favorites, Snackbar.LENGTH_LONG)
                            .setAction(R.string.choose_folder, v ->
                                    FolderManager.showSaveToFolderSheet(requireContext(), recipe, updated -> {
                                        recipe.setSaved(updated);
                                        adapter.notifyDataSetChanged();
                                    }))
                            .show();
                }
            }

            @Override
            public void onFailure(String message) {
                if (!isAdded()) return;
                Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
                adapter.updateLikeStatus(position, !isLiked);
            }
        });
    }

    private void showFilterSortSheet() {
        BottomSheetDialog sheet = new BottomSheetDialog(requireContext());
        View sheetView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_filter_sort, null);
        sheet.setContentView(sheetView);
        WindowInsetsHelper.configureBottomSheet(sheet, sheetView);

        ChipGroup sortGroup = sheetView.findViewById(R.id.sortChipGroup);
        ChipGroup scopeGroup = sheetView.findViewById(R.id.scopeChipGroup);
        ChipGroup timeGroup = sheetView.findViewById(R.id.maxTimeChipGroup);
        ChipGroup diffGroup = sheetView.findViewById(R.id.difficultyFilterChipGroup);
        MaterialSwitch switchOnlySaved = sheetView.findViewById(R.id.switchOnlySaved);
        MaterialSwitch switchFewIng = sheetView.findViewById(R.id.switchFewIngredients);
        MaterialButton resetBtn = sheetView.findViewById(R.id.resetSheetFiltersButton);
        MaterialButton applyBtn = sheetView.findViewById(R.id.applySheetFiltersButton);

        // Populate current values
        switch (sortOption) {
            case OLDEST: sortGroup.check(R.id.chipSortOldest); break;
            case POPULAR: sortGroup.check(R.id.chipSortPopular); break;
            case MOST_COMMENTED: sortGroup.check(R.id.chipSortCommented); break;
            case QUICKEST: sortGroup.check(R.id.chipSortQuickest); break;
            case FEWEST_INGREDIENTS: sortGroup.check(R.id.chipSortFewestIng); break;
            case TITLE_AZ: sortGroup.check(R.id.chipSortTitle); break;
            case NEWEST:
            default: sortGroup.check(R.id.chipSortNewest); break;
        }

        switch (searchScope) {
            case TITLE: scopeGroup.check(R.id.chipScopeTitle); break;
            case INGREDIENTS: scopeGroup.check(R.id.chipScopeIngredients); break;
            case ALL:
            default: scopeGroup.check(R.id.chipScopeAll); break;
        }

        if (maxCookingTime == 15) timeGroup.check(R.id.chipTime15);
        else if (maxCookingTime == 30) timeGroup.check(R.id.chipTime30);
        else if (maxCookingTime == 60) timeGroup.check(R.id.chipTime60);
        else timeGroup.check(R.id.chipTimeAny);

        switch (difficultyFilter) {
            case "easy": diffGroup.check(R.id.chipDiffEasy); break;
            case "medium": diffGroup.check(R.id.chipDiffMedium); break;
            case "hard": diffGroup.check(R.id.chipDiffHard); break;
            default: diffGroup.check(R.id.chipDiffAny); break;
        }

        switchOnlySaved.setChecked(onlySaved);
        switchFewIng.setChecked(maxFiveIngredients);

        resetBtn.setOnClickListener(v -> {
            sortGroup.check(R.id.chipSortNewest);
            scopeGroup.check(R.id.chipScopeAll);
            timeGroup.check(R.id.chipTimeAny);
            diffGroup.check(R.id.chipDiffAny);
            switchOnlySaved.setChecked(false);
            switchFewIng.setChecked(false);
        });

        applyBtn.setOnClickListener(v -> {
            int sortId = sortGroup.getCheckedChipId();
            if (sortId == R.id.chipSortOldest) sortOption = SortOption.OLDEST;
            else if (sortId == R.id.chipSortPopular) sortOption = SortOption.POPULAR;
            else if (sortId == R.id.chipSortCommented) sortOption = SortOption.MOST_COMMENTED;
            else if (sortId == R.id.chipSortQuickest) sortOption = SortOption.QUICKEST;
            else if (sortId == R.id.chipSortFewestIng) sortOption = SortOption.FEWEST_INGREDIENTS;
            else if (sortId == R.id.chipSortTitle) sortOption = SortOption.TITLE_AZ;
            else sortOption = SortOption.NEWEST;

            int scopeId = scopeGroup.getCheckedChipId();
            if (scopeId == R.id.chipScopeTitle) searchScope = SearchScope.TITLE;
            else if (scopeId == R.id.chipScopeIngredients) searchScope = SearchScope.INGREDIENTS;
            else searchScope = SearchScope.ALL;

            int timeId = timeGroup.getCheckedChipId();
            if (timeId == R.id.chipTime15) maxCookingTime = 15;
            else if (timeId == R.id.chipTime30) maxCookingTime = 30;
            else if (timeId == R.id.chipTime60) maxCookingTime = 60;
            else maxCookingTime = 0;

            int diffId = diffGroup.getCheckedChipId();
            if (diffId == R.id.chipDiffEasy) difficultyFilter = "easy";
            else if (diffId == R.id.chipDiffMedium) difficultyFilter = "medium";
            else if (diffId == R.id.chipDiffHard) difficultyFilter = "hard";
            else difficultyFilter = "";

            onlySaved = switchOnlySaved.isChecked();
            maxFiveIngredients = switchFewIng.isChecked();

            sheet.dismiss();
            applyFiltersAndSort();
        });

        sheet.show();
    }

    private void resetAllFilters() {
        selectedCategory = CategoryHelper.CAT_ALL;
        searchQuery = "";
        if (searchInput.getText() != null) searchInput.setText("");
        sortOption = SortOption.NEWEST;
        searchScope = SearchScope.ALL;
        maxCookingTime = 0;
        difficultyFilter = "";
        onlySaved = false;
        maxFiveIngredients = false;
        setupCategoryChips();
        applyFiltersAndSort();
    }

    private void applyFiltersAndSort() {
        if (!isAdded() || getContext() == null) return;

        List<Recipe> result = new ArrayList<>();
        String q = searchQuery.toLowerCase(Locale.getDefault());

        for (Recipe r : allRecipes) {
            // Category filter
            if (!CategoryHelper.CAT_ALL.equals(selectedCategory)) {
                if (!selectedCategory.equals(CategoryHelper.normalize(r.getCategoryId()))) {
                    continue;
                }
            }
            // Only saved
            if (onlySaved && !r.isSaved()) continue;

            // Max cooking time
            if (maxCookingTime > 0) {
                int time = r.getCookingTimeMinutes();
                if (time <= 0 || time > maxCookingTime) continue;
            }

            // Difficulty
            if (!difficultyFilter.isEmpty() && !difficultyFilter.equals(r.getDifficulty())) {
                continue;
            }

            // Up to 5 ingredients
            if (maxFiveIngredients && r.getIngredientsCount() > 5) {
                continue;
            }

            // Text search
            if (!q.isEmpty() && !matchesQuery(r, q)) {
                continue;
            }

            result.add(r);
        }

        Collections.sort(result, buildComparator());
        adapter.updateRecipes(result);
        updateActiveFiltersBar();
        updateEmptyState(result.isEmpty());
    }

    private boolean matchesQuery(Recipe r, String lowerQuery) {
        String title = safeLower(r.getTitle());
        String ingredients = safeLower(r.getIngredients());

        if (searchScope == SearchScope.TITLE) {
            return title.contains(lowerQuery);
        }
        if (searchScope == SearchScope.INGREDIENTS) {
            return ingredients.contains(lowerQuery);
        }

        String desc = safeLower(r.getDescription());
        String instructions = safeLower(r.getInstructions());
        String email = safeLower(r.getUserEmail());
        String nick = r.getUserId() != null ? userNicknames.getOrDefault(r.getUserId(), "") : "";

        return title.contains(lowerQuery)
                || desc.contains(lowerQuery)
                || ingredients.contains(lowerQuery)
                || instructions.contains(lowerQuery)
                || email.contains(lowerQuery)
                || nick.contains(lowerQuery);
    }

    private static String safeLower(String val) {
        return val != null ? val.toLowerCase(Locale.getDefault()) : "";
    }

    private Comparator<Recipe> buildComparator() {
        switch (sortOption) {
            case OLDEST:
                return (a, b) -> Long.compare(a.getTimestamp(), b.getTimestamp());
            case POPULAR:
                return (a, b) -> {
                    int cmp = Integer.compare(b.getLikesCount(), a.getLikesCount());
                    if (cmp != 0) return cmp;
                    cmp = Integer.compare(b.getCommentsCount(), a.getCommentsCount());
                    return cmp != 0 ? cmp : Long.compare(b.getTimestamp(), a.getTimestamp());
                };
            case MOST_COMMENTED:
                return (a, b) -> {
                    int cmp = Integer.compare(b.getCommentsCount(), a.getCommentsCount());
                    if (cmp != 0) return cmp;
                    return Long.compare(b.getTimestamp(), a.getTimestamp());
                };
            case QUICKEST:
                return (a, b) -> {
                    int tA = a.getCookingTimeMinutes();
                    int tB = b.getCookingTimeMinutes();
                    if (tA > 0 && tB > 0) return Integer.compare(tA, tB);
                    if (tA > 0) return -1;
                    if (tB > 0) return 1;
                    return Long.compare(b.getTimestamp(), a.getTimestamp());
                };
            case FEWEST_INGREDIENTS:
                return (a, b) -> {
                    int cA = a.getIngredientsCount();
                    int cB = b.getIngredientsCount();
                    if (cA > 0 && cB > 0) return Integer.compare(cA, cB);
                    if (cA > 0) return -1;
                    if (cB > 0) return 1;
                    return Long.compare(b.getTimestamp(), a.getTimestamp());
                };
            case TITLE_AZ:
                return (a, b) -> safeLower(a.getTitle()).compareTo(safeLower(b.getTitle()));
            case NEWEST:
            default:
                return (a, b) -> Long.compare(b.getTimestamp(), a.getTimestamp());
        }
    }

    private void updateActiveFiltersBar() {
        if (AppPreferences.isAnimationsEnabled(requireContext())) {
            TransitionManager.beginDelayedTransition(rootLayout);
        }
        activeFiltersChipGroup.removeAllViews();

        if (sortOption != SortOption.NEWEST) {
            addActiveSummaryChip(getSortLabel(sortOption), () -> {
                sortOption = SortOption.NEWEST;
                applyFiltersAndSort();
            });
        }
        if (searchScope != SearchScope.ALL) {
            String scopeLabel = getString(searchScope == SearchScope.TITLE
                    ? R.string.scope_title : R.string.scope_ingredients);
            addActiveSummaryChip(scopeLabel, () -> {
                searchScope = SearchScope.ALL;
                applyFiltersAndSort();
            });
        }
        if (maxCookingTime > 0) {
            addActiveSummaryChip("≤ " + getString(R.string.cooking_time_fmt, maxCookingTime), () -> {
                maxCookingTime = 0;
                applyFiltersAndSort();
            });
        }
        if (!difficultyFilter.isEmpty()) {
            addActiveSummaryChip(CategoryHelper.getDifficultyDisplayName(requireContext(), difficultyFilter), () -> {
                difficultyFilter = "";
                applyFiltersAndSort();
            });
        }
        if (onlySaved) {
            addActiveSummaryChip(getString(R.string.only_saved_switch), () -> {
                onlySaved = false;
                applyFiltersAndSort();
            });
        }
        if (maxFiveIngredients) {
            addActiveSummaryChip(getString(R.string.few_ingredients_switch), () -> {
                maxFiveIngredients = false;
                applyFiltersAndSort();
            });
        }

        boolean hasActive = activeFiltersChipGroup.getChildCount() > 0;
        activeFiltersScroll.setVisibility(hasActive ? View.VISIBLE : View.GONE);
        filterSortButton.setBackgroundTintList(ContextCompat.getColorStateList(requireContext(),
                hasActive ? R.color.active_button : R.color.surface));
        filterSortButton.setIconTint(ContextCompat.getColorStateList(requireContext(),
                hasActive ? R.color.white : R.color.text_primary));
    }

    private void addActiveSummaryChip(String label, Runnable onClose) {
        Chip chip = new Chip(requireContext());
        chip.setText(label);
        chip.setCloseIconVisible(true);
        chip.setChipBackgroundColorResource(R.color.surface_soft);
        chip.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_primary));
        chip.setOnCloseIconClickListener(v -> onClose.run());
        activeFiltersChipGroup.addView(chip);
    }

    private String getSortLabel(SortOption option) {
        switch (option) {
            case OLDEST: return getString(R.string.sort_oldest);
            case POPULAR: return getString(R.string.sort_popular);
            case MOST_COMMENTED: return getString(R.string.sort_commented);
            case QUICKEST: return getString(R.string.sort_quickest);
            case FEWEST_INGREDIENTS: return getString(R.string.sort_fewest_ingredients);
            case TITLE_AZ: return getString(R.string.sort_title_az);
            case NEWEST:
            default: return getString(R.string.sort_newest);
        }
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

    private void updateEmptyState(boolean isEmpty) {
        if (emptyContainer == null) return;
        boolean loading = progressBar != null && progressBar.getVisibility() == View.VISIBLE;
        emptyContainer.setVisibility(!loading && isEmpty ? View.VISIBLE : View.GONE);
        boolean hasFilters = !CategoryHelper.CAT_ALL.equals(selectedCategory)
                || !searchQuery.isEmpty()
                || sortOption != SortOption.NEWEST
                || searchScope != SearchScope.ALL
                || maxCookingTime > 0
                || !difficultyFilter.isEmpty()
                || onlySaved
                || maxFiveIngredients;
        emptyResetFiltersButton.setVisibility(hasFilters ? View.VISIBLE : View.GONE);
    }
}
