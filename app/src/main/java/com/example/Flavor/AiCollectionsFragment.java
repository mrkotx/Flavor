package com.example.Flavor;

import android.animation.ObjectAnimator;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.Flavor.Models.Recipe;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AI Chef collections screen that generates themed recipe sets and blends matching community recipes.
 */
public class AiCollectionsFragment extends Fragment {

    private TextView providerBadge;
    private MaterialButton regenerateButton;
    private TextInputEditText customPromptInput;
    private MaterialButton generateCustomButton;
    private ChipGroup themeChipGroup;
    private MaterialCardView loadingCard;
    private MaterialCardView errorCard;
    private TextView errorText;
    private MaterialButton retryButton;
    private MaterialButton openSettingsButton;
    private MaterialCardView summaryCard;
    private TextView collectionTitleView;
    private TextView collectionSubtitleView;
    private TextView chefTipView;
    private RecyclerView recyclerView;

    private RecipeAdapter adapter;
    private final List<Recipe> currentDisplayedRecipes = new ArrayList<>();
    private final List<Recipe> communityCatalog = new ArrayList<>();
    private final Map<String, Recipe> communityById = new HashMap<>();
    private final Set<String> savedRecipeIds = new HashSet<>();

    private String activePrompt = "";
    private ObjectAnimator pulseAnimator;
    private boolean hasLoadedOnce = false;

    private FirebaseAuth auth;
    private DatabaseReference recipesRef;
    private DatabaseReference savedRef;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_ai_collections, container, false);

        providerBadge = view.findViewById(R.id.aiProviderBadge);
        regenerateButton = view.findViewById(R.id.aiRegenerateButton);
        customPromptInput = view.findViewById(R.id.customAiPromptInput);
        generateCustomButton = view.findViewById(R.id.generateCustomAiButton);
        themeChipGroup = view.findViewById(R.id.aiThemeChipGroup);
        loadingCard = view.findViewById(R.id.aiLoadingCard);
        errorCard = view.findViewById(R.id.aiErrorCard);
        errorText = view.findViewById(R.id.aiErrorText);
        retryButton = view.findViewById(R.id.aiRetryButton);
        openSettingsButton = view.findViewById(R.id.aiOpenSettingsButton);
        summaryCard = view.findViewById(R.id.aiSummaryCard);
        collectionTitleView = view.findViewById(R.id.aiCollectionTitle);
        collectionSubtitleView = view.findViewById(R.id.aiCollectionSubtitle);
        chefTipView = view.findViewById(R.id.aiChefTip);
        recyclerView = view.findViewById(R.id.aiRecipesRecyclerView);

        auth = FirebaseAuth.getInstance();
        recipesRef = FirebaseDatabase.getInstance().getReference("Recipes");
        savedRef = FirebaseDatabase.getInstance().getReference("SavedRecipes");

        recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
        adapter = new RecipeAdapter(
                currentDisplayedRecipes,
                this::openRecipeDetail,
                this::handleLikeToggle,
                (recipe, pos) -> FolderManager.showSaveToFolderSheet(requireContext(), recipe, savedNow -> {
                    recipe.setSaved(savedNow);
                    adapter.notifyItemChanged(pos);
                })
        );
        recyclerView.setAdapter(adapter);

        updateProviderBadge();
        setupThemeChips();
        setupListeners();
        loadCommunityAndSaved();

        return view;
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded()) {
            updateProviderBadge();
            refreshSavedFlags();
            if (!hasLoadedOnce) {
                hasLoadedOnce = true;
                loadCollection(activePrompt, false);
            }
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        updateProviderBadge();
        refreshSavedFlags();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        stopLoadingPulse();
    }

    public void onPreferencesUpdated() {
        updateProviderBadge();
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void updateProviderBadge() {
        if (!isAdded() || getContext() == null) return;
        String provider = AppPreferences.getAiProvider(requireContext());
        if (AppPreferences.PROVIDER_GEMINI.equals(provider)) {
            providerBadge.setText(R.string.ai_provider_badge_gemini);
        } else if (AppPreferences.PROVIDER_GROQ.equals(provider)) {
            providerBadge.setText(R.string.ai_provider_badge_groq);
        } else if (AppPreferences.PROVIDER_OPENAI.equals(provider)) {
            providerBadge.setText(R.string.ai_provider_badge_openai);
        } else {
            providerBadge.setText(R.string.ai_provider_badge_free);
        }
    }

    private void setupThemeChips() {
        int[] themeResIds = {
                R.string.ai_theme_quick,
                R.string.ai_theme_protein,
                R.string.ai_theme_healthy,
                R.string.ai_theme_budget,
                R.string.ai_theme_dessert,
                R.string.ai_theme_street
        };
        themeChipGroup.removeAllViews();
        for (int i = 0; i < themeResIds.length; i++) {
            String label = getString(themeResIds[i]);
            Chip chip = new Chip(requireContext());
            chip.setText(label);
            chip.setCheckable(true);
            chip.setCheckedIconVisible(false);
            chip.setChipStrokeWidth(1f);
            chip.setChipStrokeColorResource(R.color.border_medium);

            boolean first = (i == 0);
            chip.setChecked(first);
            styleThemeChip(chip, first);
            if (first) activePrompt = label;

            chip.setOnCheckedChangeListener((btn, isChecked) -> {
                styleThemeChip(chip, isChecked);
                if (isChecked) {
                    activePrompt = label;
                    loadCollection(activePrompt, false);
                }
            });
            themeChipGroup.addView(chip);
        }
    }

    private void styleThemeChip(Chip chip, boolean selected) {
        if (getContext() == null) return;
        chip.setChipBackgroundColorResource(selected ? R.color.active_button : R.color.surface);
        chip.setTextColor(ContextCompat.getColor(requireContext(),
                selected ? R.color.white : R.color.text_primary));
    }

    private void setupListeners() {
        providerBadge.setOnClickListener(v -> openSettings());
        openSettingsButton.setOnClickListener(v -> openSettings());

        regenerateButton.setOnClickListener(v -> {
            if (!activePrompt.isEmpty()) {
                loadCollection(activePrompt, true);
            }
        });

        retryButton.setOnClickListener(v -> {
            if (!activePrompt.isEmpty()) {
                loadCollection(activePrompt, true);
            }
        });

        generateCustomButton.setOnClickListener(v -> triggerCustomPrompt());
        customPromptInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                triggerCustomPrompt();
                return true;
            }
            return false;
        });
    }

    private void triggerCustomPrompt() {
        String prompt = customPromptInput.getText() != null
                ? customPromptInput.getText().toString().trim() : "";
        if (prompt.isEmpty()) {
            Toast.makeText(getContext(), R.string.ai_empty_prompt, Toast.LENGTH_SHORT).show();
            return;
        }
        themeChipGroup.clearCheck();
        activePrompt = prompt;
        loadCollection(activePrompt, false);
    }

    private void loadCommunityAndSaved() {
        recipesRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!isAdded()) return;
                communityCatalog.clear();
                communityById.clear();
                for (DataSnapshot ds : snapshot.getChildren()) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> map = (Map<String, Object>) ds.getValue();
                    if (map != null) {
                        Recipe r = new Recipe(map);
                        r.setId(ds.getKey());
                        communityCatalog.add(r);
                        communityById.put(r.getId(), r);
                    }
                }
                refreshSavedFlags();
                if (!hasLoadedOnce && !isHidden()) {
                    hasLoadedOnce = true;
                    loadCollection(activePrompt, false);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (isAdded() && !hasLoadedOnce && !isHidden()) {
                    hasLoadedOnce = true;
                    loadCollection(activePrompt, false);
                }
            }
        });
    }

    private void refreshSavedFlags() {
        FirebaseUser user = auth != null ? auth.getCurrentUser() : null;
        if (user == null) {
            savedRecipeIds.clear();
            applySavedFlagsToDisplayed();
            return;
        }
        savedRef.child(user.getUid()).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!isAdded()) return;
                savedRecipeIds.clear();
                for (DataSnapshot ds : snapshot.getChildren()) {
                    if (ds.getKey() != null) savedRecipeIds.add(ds.getKey());
                }
                applySavedFlagsToDisplayed();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {}
        });
    }

    private void applySavedFlagsToDisplayed() {
        for (Recipe r : currentDisplayedRecipes) {
            r.setSaved(r.getId() != null && savedRecipeIds.contains(r.getId()));
        }
        if (adapter != null) {
            adapter.updateRecipes(currentDisplayedRecipes);
        }
    }

    private void loadCollection(String prompt, boolean forceRefresh) {
        if (!isAdded() || getContext() == null || TextUtils.isEmpty(prompt)) return;

        if (forceRefresh || !AiRecipeService.hasCachedCollection(requireContext(), prompt)) {
            int remainingCooldown = AiRecipeService.getRemainingCooldownSeconds(requireContext());
            if (remainingCooldown > 0) {
                AiRateLimitDialog.show(requireContext(), remainingCooldown,
                        this::openSettings, () -> loadCollection(prompt, forceRefresh));
                return;
            }
        }

        showStateLoading();
        AiRecipeService.curateCollection(requireContext(), prompt, communityCatalog, forceRefresh,
                new AiRecipeService.Callback<AiRecipeService.AiCollectionResult>() {
                    @Override
                    public void onSuccess(AiRecipeService.AiCollectionResult result) {
                        if (!isAdded() || getContext() == null) return;
                        stopLoadingPulse();
                        loadingCard.setVisibility(View.GONE);
                        errorCard.setVisibility(View.GONE);
                        summaryCard.setVisibility(View.VISIBLE);
                        recyclerView.setVisibility(View.VISIBLE);

                        collectionTitleView.setText(result.collectionTitle);
                        collectionSubtitleView.setText(result.collectionSubtitle);
                        if (!TextUtils.isEmpty(result.chefTip)) {
                            chefTipView.setVisibility(View.VISIBLE);
                            chefTipView.setText(getString(R.string.ai_chef_tip_prefix, result.chefTip));
                        } else {
                            chefTipView.setVisibility(View.GONE);
                        }

                        currentDisplayedRecipes.clear();
                        // Blend matching community recipes first, then generated recipes
                        for (String matchedId : result.matchedCommunityIds) {
                            Recipe communityMatch = communityById.get(matchedId);
                            if (communityMatch != null) {
                                communityMatch.setSaved(savedRecipeIds.contains(matchedId));
                                currentDisplayedRecipes.add(communityMatch);
                            }
                        }
                        for (Recipe aiRecipe : result.generatedRecipes) {
                            aiRecipe.setSaved(savedRecipeIds.contains(aiRecipe.getId()));
                            currentDisplayedRecipes.add(aiRecipe);
                        }

                        adapter.updateRecipes(currentDisplayedRecipes);
                        AnimationHelper.runLayoutAnimation(recyclerView);
                    }

                    @Override
                    public void onRateLimited(int remainingSeconds) {
                        if (!isAdded() || getContext() == null) return;
                        stopLoadingPulse();
                        loadingCard.setVisibility(View.GONE);
                        errorCard.setVisibility(View.GONE);
                        if (!currentDisplayedRecipes.isEmpty()) {
                            summaryCard.setVisibility(View.VISIBLE);
                            recyclerView.setVisibility(View.VISIBLE);
                        }
                        AiRateLimitDialog.show(requireContext(), remainingSeconds,
                                AiCollectionsFragment.this::openSettings,
                                () -> loadCollection(prompt, forceRefresh));
                    }

                    @Override
                    public void onError(String message) {
                        if (!isAdded() || getContext() == null) return;
                        stopLoadingPulse();
                        loadingCard.setVisibility(View.GONE);
                        summaryCard.setVisibility(View.GONE);
                        recyclerView.setVisibility(View.GONE);
                        errorCard.setVisibility(View.VISIBLE);
                        errorText.setText(getString(R.string.ai_error_prefix, message));
                    }
                });
    }

    private void showStateLoading() {
        errorCard.setVisibility(View.GONE);
        summaryCard.setVisibility(View.GONE);
        recyclerView.setVisibility(View.GONE);
        loadingCard.setVisibility(View.VISIBLE);
        stopLoadingPulse();
        pulseAnimator = AnimationHelper.startPulse(loadingCard);
    }

    private void stopLoadingPulse() {
        if (pulseAnimator != null) {
            pulseAnimator.cancel();
            pulseAnimator = null;
        }
        if (loadingCard != null) {
            loadingCard.setAlpha(1.0f);
            loadingCard.setScaleX(1.0f);
            loadingCard.setScaleY(1.0f);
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
                    savedRecipeIds.add(recipe.getId());
                } else {
                    savedRecipeIds.remove(recipe.getId());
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

    private void openRecipeDetail(Recipe recipe) {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).openRecipeDetail(recipe);
        }
    }

    private void openSettings() {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).openSettings();
        }
    }
}
