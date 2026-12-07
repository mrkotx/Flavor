package com.example.Flavor;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.transition.TransitionManager;

import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.FirebaseDatabase;

import java.util.concurrent.Executors;

/**
 * Application settings screen: language, theme, animations, AI Chef API config, and account tools.
 */
public class SettingsFragment extends Fragment {

    private static final String[] PROVIDER_IDS = {
            AppPreferences.PROVIDER_FREE,
            AppPreferences.PROVIDER_GEMINI,
            AppPreferences.PROVIDER_GROQ,
            AppPreferences.PROVIDER_OPENAI
    };

    private ViewGroup rootLayout;
    private ViewGroup aiSettingsCardContent;
    private MaterialButtonToggleGroup langToggleGroup;
    private MaterialButtonToggleGroup themeToggleGroup;
    private MaterialSwitch switchAnimations;
    private MaterialSwitch switchCompactCards;

    private AutoCompleteTextView aiProviderSpinner;
    private TextView aiFreeNote;
    private TextInputLayout aiApiKeyLayout;
    private TextInputEditText aiApiKeyInput;
    private TextInputLayout aiModelLayout;
    private TextInputEditText aiModelInput;
    private TextInputLayout aiCustomUrlLayout;
    private TextInputEditText aiCustomUrlInput;
    private MaterialButton saveAiConfigButton;
    private MaterialButton testAiConnectionButton;
    private MaterialButton clearAiCacheButton;

    private LinearLayout accountActionsContainer;
    private MaterialButton changeNicknameButton;
    private MaterialButton resetPasswordButton;
    private MaterialButton settingsLogoutButton;
    private MaterialButton clearImageCacheButton;

    private String selectedProvider = AppPreferences.PROVIDER_FREE;
    private boolean isInitializing = true;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_settings, container, false);

        rootLayout = view.findViewById(R.id.settingsRootLayout);
        aiSettingsCardContent = view.findViewById(R.id.aiSettingsCardContent);
        ImageButton backButton = view.findViewById(R.id.settingsBackButton);
        langToggleGroup = view.findViewById(R.id.langToggleGroup);
        themeToggleGroup = view.findViewById(R.id.themeToggleGroup);
        switchAnimations = view.findViewById(R.id.switchAnimations);
        switchCompactCards = view.findViewById(R.id.switchCompactCards);

        aiProviderSpinner = view.findViewById(R.id.aiProviderSpinner);
        aiFreeNote = view.findViewById(R.id.aiFreeNote);
        aiApiKeyLayout = view.findViewById(R.id.aiApiKeyLayout);
        aiApiKeyInput = view.findViewById(R.id.aiApiKeyInput);
        aiModelLayout = view.findViewById(R.id.aiModelLayout);
        aiModelInput = view.findViewById(R.id.aiModelInput);
        aiCustomUrlLayout = view.findViewById(R.id.aiCustomUrlLayout);
        aiCustomUrlInput = view.findViewById(R.id.aiCustomUrlInput);
        saveAiConfigButton = view.findViewById(R.id.saveAiConfigButton);
        testAiConnectionButton = view.findViewById(R.id.testAiConnectionButton);
        clearAiCacheButton = view.findViewById(R.id.clearAiCacheButton);

        accountActionsContainer = view.findViewById(R.id.settingsAccountActions);
        changeNicknameButton = view.findViewById(R.id.changeNicknameButton);
        resetPasswordButton = view.findViewById(R.id.resetPasswordButton);
        settingsLogoutButton = view.findViewById(R.id.settingsLogoutButton);
        clearImageCacheButton = view.findViewById(R.id.clearImageCacheButton);

        backButton.setOnClickListener(v -> {
            if (getActivity() != null) {
                getActivity().getSupportFragmentManager().popBackStack();
            }
        });

        bindInitialState();
        setupListeners();
        return view;
    }

    private void bindInitialState() {
        isInitializing = true;

        String lang = AppPreferences.getLanguageTag(requireContext());
        if (AppPreferences.LANG_EN.equals(lang)) {
            langToggleGroup.check(R.id.btnLangEn);
        } else if (AppPreferences.LANG_RU.equals(lang)) {
            langToggleGroup.check(R.id.btnLangRu);
        } else {
            langToggleGroup.check(R.id.btnLangSystem);
        }

        int themeMode = AppPreferences.getThemeMode(requireContext());
        if (themeMode == AppPreferences.THEME_LIGHT) {
            themeToggleGroup.check(R.id.btnThemeLight);
        } else if (themeMode == AppPreferences.THEME_DARK) {
            themeToggleGroup.check(R.id.btnThemeDark);
        } else {
            themeToggleGroup.check(R.id.btnThemeSystem);
        }

        switchAnimations.setChecked(AppPreferences.isAnimationsEnabled(requireContext()));
        switchCompactCards.setChecked(AppPreferences.isCompactCards(requireContext()));

        // AI Provider
        selectedProvider = AppPreferences.getAiProvider(requireContext());
        String[] providerLabels = {
                getString(R.string.provider_free),
                getString(R.string.provider_gemini),
                getString(R.string.provider_groq),
                getString(R.string.provider_openai)
        };
        ArrayAdapter<String> providerAdapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                providerLabels
        );
        aiProviderSpinner.setAdapter(providerAdapter);

        int selectedIndex = 0;
        for (int i = 0; i < PROVIDER_IDS.length; i++) {
            if (PROVIDER_IDS[i].equals(selectedProvider)) {
                selectedIndex = i;
                break;
            }
        }
        aiProviderSpinner.setText(providerLabels[selectedIndex], false);
        aiApiKeyInput.setText(AppPreferences.getAiApiKey(requireContext()));
        aiModelInput.setText(AppPreferences.getAiModel(requireContext()));
        aiCustomUrlInput.setText(AppPreferences.getAiCustomUrl(requireContext()));
        updateAiFieldsVisibility(false);

        refreshAccountSection();
        isInitializing = false;
    }

    private void setupListeners() {
        langToggleGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isInitializing || !isChecked) return;
            String newLang = AppPreferences.LANG_SYSTEM;
            if (checkedId == R.id.btnLangEn) newLang = AppPreferences.LANG_EN;
            else if (checkedId == R.id.btnLangRu) newLang = AppPreferences.LANG_RU;

            if (!newLang.equals(AppPreferences.getLanguageTag(requireContext()))) {
                AppPreferences.setLanguageTag(requireContext(), newLang);
            }
        });

        themeToggleGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isInitializing || !isChecked) return;
            int mode = AppPreferences.THEME_SYSTEM;
            if (checkedId == R.id.btnThemeLight) mode = AppPreferences.THEME_LIGHT;
            else if (checkedId == R.id.btnThemeDark) mode = AppPreferences.THEME_DARK;
            AppPreferences.setThemeMode(requireContext(), mode);
        });

        switchAnimations.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isInitializing) return;
            AppPreferences.setAnimationsEnabled(requireContext(), isChecked);
            notifyActivityPrefsChanged();
        });

        switchCompactCards.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isInitializing) return;
            AppPreferences.setCompactCards(requireContext(), isChecked);
            notifyActivityPrefsChanged();
        });

        aiProviderSpinner.setOnItemClickListener((parent, view, position, id) -> {
            String newProvider = PROVIDER_IDS[position];
            if (!newProvider.equals(selectedProvider)) {
                selectedProvider = newProvider;
                aiModelInput.setText(AppPreferences.getDefaultModelForProvider(selectedProvider));
                updateAiFieldsVisibility(true);
            }
        });

        saveAiConfigButton.setOnClickListener(v -> {
            saveAiConfig();
            Snackbar.make(rootLayout, R.string.ai_config_saved, Snackbar.LENGTH_SHORT).show();
            notifyActivityPrefsChanged();
        });

        testAiConnectionButton.setOnClickListener(v -> {
            saveAiConfig();
            testAiConnectionButton.setEnabled(false);
            testAiConnectionButton.setText(R.string.testing_connection);
            String apiKey = textOf(aiApiKeyInput);
            String model = textOf(aiModelInput);
            String customUrl = textOf(aiCustomUrlInput);

            AiRecipeService.testConnection(requireContext(), selectedProvider, apiKey, model, customUrl,
                    new AiRecipeService.Callback<String>() {
                        @Override
                        public void onSuccess(String result) {
                            if (!isAdded()) return;
                            testAiConnectionButton.setEnabled(true);
                            testAiConnectionButton.setText(R.string.test_ai_connection);
                            Snackbar.make(rootLayout, getString(R.string.ai_test_success, result), Snackbar.LENGTH_LONG).show();
                        }

                        @Override
                        public void onRateLimited(int remainingSeconds) {
                            if (!isAdded() || getContext() == null) return;
                            testAiConnectionButton.setEnabled(true);
                            testAiConnectionButton.setText(R.string.test_ai_connection);
                            AiRateLimitDialog.show(requireContext(), remainingSeconds, null,
                                    () -> testAiConnectionButton.performClick());
                        }

                        @Override
                        public void onError(String message) {
                            if (!isAdded()) return;
                            testAiConnectionButton.setEnabled(true);
                            testAiConnectionButton.setText(R.string.test_ai_connection);
                            Snackbar.make(rootLayout, getString(R.string.ai_test_failed, message), Snackbar.LENGTH_LONG).show();
                        }
                    });
        });

        clearAiCacheButton.setOnClickListener(v -> {
            AppPreferences.clearAiCache(requireContext());
            Toast.makeText(getContext(), R.string.ai_cache_cleared, Toast.LENGTH_SHORT).show();
        });

        changeNicknameButton.setOnClickListener(v -> showChangeNicknameDialog());
        resetPasswordButton.setOnClickListener(v -> sendPasswordReset());
        settingsLogoutButton.setOnClickListener(v -> {
            FirebaseAuth.getInstance().signOut();
            Toast.makeText(getContext(), R.string.logged_out, Toast.LENGTH_SHORT).show();
            refreshAccountSection();
            if (getActivity() != null) {
                getActivity().getSupportFragmentManager().popBackStack();
            }
        });

        clearImageCacheButton.setOnClickListener(v -> {
            Glide.get(requireContext()).clearMemory();
            Executors.newSingleThreadExecutor().execute(() ->
                    Glide.get(requireContext().getApplicationContext()).clearDiskCache());
            Toast.makeText(getContext(), R.string.image_cache_cleared, Toast.LENGTH_SHORT).show();
        });
    }

    private void updateAiFieldsVisibility(boolean animate) {
        if (animate && AppPreferences.isAnimationsEnabled(requireContext())) {
            TransitionManager.beginDelayedTransition(aiSettingsCardContent);
        }
        boolean isFree = AppPreferences.PROVIDER_FREE.equals(selectedProvider);
        boolean isOpenAi = AppPreferences.PROVIDER_OPENAI.equals(selectedProvider);
        aiFreeNote.setVisibility(isFree ? View.VISIBLE : View.GONE);
        aiApiKeyLayout.setVisibility(isFree ? View.GONE : View.VISIBLE);
        aiModelLayout.setVisibility(View.VISIBLE);
        aiCustomUrlLayout.setVisibility(isOpenAi ? View.VISIBLE : View.GONE);
    }

    private void saveAiConfig() {
        AppPreferences.setAiProvider(requireContext(), selectedProvider);
        AppPreferences.setAiApiKey(requireContext(), textOf(aiApiKeyInput));
        AppPreferences.setAiModel(requireContext(), textOf(aiModelInput));
        AppPreferences.setAiCustomUrl(requireContext(), textOf(aiCustomUrlInput));
    }

    private void refreshAccountSection() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        accountActionsContainer.setVisibility(user != null ? View.VISIBLE : View.GONE);
    }

    private void showChangeNicknameDialog() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;

        TextInputEditText input = new TextInputEditText(requireContext());
        input.setHint(R.string.nickname_hint);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(requireContext());
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle(R.string.change_nickname)
                .setView(container)
                .setPositiveButton(R.string.save_button, (d, w) -> {
                    String nick = textOf(input);
                    if (nick.isEmpty()) {
                        Toast.makeText(getContext(), R.string.err_enter_nickname, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    FirebaseDatabase.getInstance().getReference("Users")
                            .child(user.getUid()).child("nickname").setValue(nick)
                            .addOnSuccessListener(unused -> {
                                if (isAdded()) {
                                    Toast.makeText(getContext(), R.string.nickname_updated, Toast.LENGTH_SHORT).show();
                                }
                            });
                })
                .setNegativeButton(R.string.cancel, null)
                .create();
        dialog.show();
        WindowInsetsHelper.configureDialogForKeyboard(dialog);
    }

    private void sendPasswordReset() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || TextUtils.isEmpty(user.getEmail())) return;
        String email = user.getEmail();
        FirebaseAuth.getInstance().sendPasswordResetEmail(email)
                .addOnSuccessListener(unused -> {
                    if (isAdded()) {
                        Snackbar.make(rootLayout, getString(R.string.reset_email_sent, email), Snackbar.LENGTH_LONG).show();
                    }
                })
                .addOnFailureListener(e -> {
                    if (isAdded()) {
                        Snackbar.make(rootLayout, getString(R.string.error_fmt, e.getMessage()), Snackbar.LENGTH_SHORT).show();
                    }
                });
    }

    private void notifyActivityPrefsChanged() {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).notifyPreferencesUpdated();
        }
    }

    private static String textOf(TextInputEditText editText) {
        return editText.getText() != null ? editText.getText().toString().trim() : "";
    }
}
