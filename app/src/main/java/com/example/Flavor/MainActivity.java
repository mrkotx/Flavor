package com.example.Flavor;

import android.os.Bundle;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.example.Flavor.Models.Recipe;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.card.MaterialCardView;

/**
 * Main navigation shell hosting 5 preserved top-level tabs and animated detail/settings overlays.
 */
public class MainActivity extends AppCompatActivity {

    private static final String KEY_ACTIVE_TAG = "active_tab_tag";

    private static final String TAG_FEED = "tab_feed";
    private static final String TAG_AI = "tab_ai";
    private static final String TAG_ADD = "tab_add";
    private static final String TAG_SAVED = "tab_saved";
    private static final String TAG_PROFILE = "tab_profile";

    private BottomNavigationView bottomNavigation;
    private MaterialCardView bottomNavCard;
    private String activeTabTag = TAG_FEED;
    private boolean isImeVisible = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        bottomNavigation = findViewById(R.id.bottomNavigation);
        bottomNavCard = findViewById(R.id.bottomNavCard);

        WindowInsetsHelper.applyActivityInsets(findViewById(R.id.main), imeVisible -> {
            this.isImeVisible = imeVisible;
            updateBottomBarVisibility();
        });

        FragmentManager fm = getSupportFragmentManager();
        if (savedInstanceState != null) {
            activeTabTag = savedInstanceState.getString(KEY_ACTIVE_TAG, TAG_FEED);
        } else {
            FeedFragment feedFragment = new FeedFragment();
            fm.beginTransaction()
                    .add(R.id.contentContainer, feedFragment, TAG_FEED)
                    .commit();
            activeTabTag = TAG_FEED;
        }

        bottomNavigation.setSelectedItemId(menuIdForTag(activeTabTag));
        bottomNavigation.setOnItemSelectedListener(item -> {
            String targetTag = tagForMenuId(item.getItemId());
            if (targetTag != null) {
                switchToTab(targetTag);
                return true;
            }
            return false;
        });

        fm.addOnBackStackChangedListener(new FragmentManager.OnBackStackChangedListener() {
            @Override
            public void onBackStackChanged() {
                updateBottomBarVisibility();
                bottomNavCard.post(() -> updateBottomBarVisibility());
            }

            @Override
            public void onBackStackChangeCommitted(@NonNull Fragment fragment, boolean pop) {
                bottomNavCard.post(() -> updateBottomBarVisibility());
            }

            @Override
            public void onBackStackChangeCancelled() {
                bottomNavCard.post(() -> updateBottomBarVisibility());
            }
        });
        fm.registerFragmentLifecycleCallbacks(new FragmentManager.FragmentLifecycleCallbacks() {
            @Override
            public void onFragmentResumed(@NonNull FragmentManager fm, @NonNull Fragment f) {
                bottomNavCard.post(() -> updateBottomBarVisibility());
            }

            @Override
            public void onFragmentViewDestroyed(@NonNull FragmentManager fm, @NonNull Fragment f) {
                bottomNavCard.post(() -> updateBottomBarVisibility());
            }

            @Override
            public void onFragmentDetached(@NonNull FragmentManager fm, @NonNull Fragment f) {
                bottomNavCard.post(() -> updateBottomBarVisibility());
            }
        }, false);
        updateBottomBarVisibility();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(KEY_ACTIVE_TAG, activeTabTag);
    }

    private void switchToTab(String targetTag) {
        FragmentManager fm = getSupportFragmentManager();
        if (fm.getBackStackEntryCount() > 0) {
            fm.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        }

        if (targetTag.equals(activeTabTag)) {
            Fragment current = fm.findFragmentByTag(activeTabTag);
            if (current != null && !current.isHidden()) {
                return;
            }
        }

        FragmentTransaction tx = fm.beginTransaction();
        if (AppPreferences.isAnimationsEnabled(this)) {
            tx.setCustomAnimations(R.anim.fade_slide_in_up, R.anim.fade_out_short);
        }

        String[] allTags = {TAG_FEED, TAG_AI, TAG_ADD, TAG_SAVED, TAG_PROFILE};
        for (String tag : allTags) {
            Fragment existing = fm.findFragmentByTag(tag);
            if (existing != null && !tag.equals(targetTag)) {
                tx.hide(existing);
            }
        }

        Fragment target = fm.findFragmentByTag(targetTag);
        if (target == null) {
            target = createTabFragment(targetTag);
            tx.add(R.id.contentContainer, target, targetTag);
        } else {
            tx.show(target);
        }

        tx.commit();
        activeTabTag = targetTag;
    }

    private Fragment createTabFragment(String tag) {
        switch (tag) {
            case TAG_AI:
                return new AiCollectionsFragment();
            case TAG_ADD:
                return new AddFragment();
            case TAG_SAVED:
                return new SavedFragment();
            case TAG_PROFILE:
                return new ProfileFragment();
            case TAG_FEED:
            default:
                return new FeedFragment();
        }
    }

    private String tagForMenuId(int itemId) {
        if (itemId == R.id.nav_feed) return TAG_FEED;
        if (itemId == R.id.nav_ai) return TAG_AI;
        if (itemId == R.id.nav_add) return TAG_ADD;
        if (itemId == R.id.nav_saved) return TAG_SAVED;
        if (itemId == R.id.nav_profile) return TAG_PROFILE;
        return null;
    }

    private int menuIdForTag(String tag) {
        if (TAG_AI.equals(tag)) return R.id.nav_ai;
        if (TAG_ADD.equals(tag)) return R.id.nav_add;
        if (TAG_SAVED.equals(tag)) return R.id.nav_saved;
        if (TAG_PROFILE.equals(tag)) return R.id.nav_profile;
        return R.id.nav_feed;
    }

    private void updateBottomBarVisibility() {
        boolean hasOverlay = getSupportFragmentManager().getBackStackEntryCount() > 0 || hasActiveOverlayFragment();
        boolean show = !hasOverlay && !isImeVisible;
        bottomNavCard.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private boolean hasActiveOverlayFragment() {
        for (Fragment f : getSupportFragmentManager().getFragments()) {
            if ((f instanceof RecipeDetailFragment || f instanceof SettingsFragment)
                    && f.isAdded() && !f.isRemoving()
                    && f.getView() != null && f.getView().getParent() != null) {
                return true;
            }
        }
        return false;
    }

    public void openRecipeDetail(Recipe recipe) {
        pushOverlayFragment(RecipeDetailFragment.newInstance(recipe));
    }

    public void openSettings() {
        pushOverlayFragment(new SettingsFragment());
    }

    private void pushOverlayFragment(Fragment overlay) {
        FragmentManager fm = getSupportFragmentManager();
        FragmentTransaction tx = fm.beginTransaction();
        if (AppPreferences.isAnimationsEnabled(this)) {
            tx.setCustomAnimations(
                    R.anim.slide_in_right,
                    R.anim.slide_out_left,
                    R.anim.slide_in_left,
                    R.anim.slide_out_right
            );
        }

        // Hide currently visible fragment so scroll/state is preserved
        for (Fragment f : fm.getFragments()) {
            if (f != null && f.isVisible()) {
                tx.hide(f);
            }
        }
        tx.add(R.id.contentContainer, overlay)
                .addToBackStack(null)
                .commit();
    }

    public void showProfileFragment() {
        bottomNavigation.setSelectedItemId(R.id.nav_profile);
    }

    public void refreshFeed() {
        Fragment feed = getSupportFragmentManager().findFragmentByTag(TAG_FEED);
        if (feed instanceof FeedFragment && feed.isAdded()) {
            ((FeedFragment) feed).loadRecipes();
        }
    }

    public void notifyPreferencesUpdated() {
        FragmentManager fm = getSupportFragmentManager();
        Fragment feed = fm.findFragmentByTag(TAG_FEED);
        if (feed instanceof FeedFragment) ((FeedFragment) feed).onPreferencesUpdated();

        Fragment saved = fm.findFragmentByTag(TAG_SAVED);
        if (saved instanceof SavedFragment) ((SavedFragment) saved).onPreferencesUpdated();

        Fragment ai = fm.findFragmentByTag(TAG_AI);
        if (ai instanceof AiCollectionsFragment) ((AiCollectionsFragment) ai).onPreferencesUpdated();
    }
}
