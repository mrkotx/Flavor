package com.example.Flavor;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.example.Flavor.Models.Recipe;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;

/**
 * Screen for authoring and publishing a new recipe with category, cooking time, and difficulty.
 */
public class AddFragment extends Fragment {

    private TextInputEditText titleInput, descriptionInput, cookingTimeInput, ingredientsInput, instructionsInput;
    private MaterialButton saveButton, cancelButton;
    private AutoCompleteTextView categorySpinner;
    private ChipGroup difficultyChipGroup;

    private String[] categoryIds;
    private String selectedCategoryId;

    private FirebaseAuth auth;
    private DatabaseReference recipesRef;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_add, container, false);

        titleInput = view.findViewById(R.id.titleInput);
        descriptionInput = view.findViewById(R.id.descriptionInput);
        cookingTimeInput = view.findViewById(R.id.cookingTimeInput);
        ingredientsInput = view.findViewById(R.id.ingredientsInput);
        instructionsInput = view.findViewById(R.id.instructionsInput);
        saveButton = view.findViewById(R.id.saveButton);
        cancelButton = view.findViewById(R.id.cancelButton);
        categorySpinner = view.findViewById(R.id.categorySpinner);
        difficultyChipGroup = view.findViewById(R.id.addDifficultyChipGroup);

        setupCategorySpinner();

        auth = FirebaseAuth.getInstance();
        recipesRef = FirebaseDatabase.getInstance().getReference("Recipes");

        saveButton.setOnClickListener(v -> checkAuthAndSave());
        cancelButton.setOnClickListener(v -> clearForm());

        return view;
    }

    private void setupCategorySpinner() {
        categoryIds = CategoryHelper.getSelectableCategoryIds();
        String[] displayNames = new String[categoryIds.length];
        for (int i = 0; i < categoryIds.length; i++) {
            displayNames[i] = CategoryHelper.getDisplayName(requireContext(), categoryIds[i]);
        }
        selectedCategoryId = categoryIds[0];

        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                displayNames
        );
        categorySpinner.setAdapter(adapter);
        categorySpinner.setText(displayNames[0], false);
        categorySpinner.setOnItemClickListener((parent, v, position, id) ->
                selectedCategoryId = categoryIds[position]);
    }

    private String getSelectedDifficulty() {
        int checkedId = difficultyChipGroup.getCheckedChipId();
        if (checkedId == R.id.chipAddDiffMedium) return "medium";
        if (checkedId == R.id.chipAddDiffHard) return "hard";
        return "easy";
    }

    private void checkAuthAndSave() {
        FirebaseUser currentUser = auth.getCurrentUser();
        if (currentUser == null) {
            showAuthRequiredDialog();
        } else {
            saveRecipeToFirebase(currentUser);
        }
    }

    private void showAuthRequiredDialog() {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.auth_required_title)
                .setMessage(R.string.auth_required_message)
                .setPositiveButton(R.string.sign_in, (d, i) -> {
                    if (getActivity() instanceof MainActivity) {
                        ((MainActivity) getActivity()).showProfileFragment();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void saveRecipeToFirebase(FirebaseUser currentUser) {
        String title = getText(titleInput);
        String description = getText(descriptionInput);
        String ingredients = getText(ingredientsInput);
        String instructions = getText(instructionsInput);
        String timeStr = getText(cookingTimeInput);

        if (title.isEmpty()) {
            titleInput.setError(getString(R.string.err_enter_title));
            titleInput.requestFocus();
            return;
        }
        if (description.isEmpty()) {
            descriptionInput.setError(getString(R.string.err_enter_desc));
            descriptionInput.requestFocus();
            return;
        }
        if (ingredients.isEmpty()) {
            ingredientsInput.setError(getString(R.string.err_enter_ingredients));
            ingredientsInput.requestFocus();
            return;
        }
        if (instructions.isEmpty()) {
            instructionsInput.setError(getString(R.string.err_enter_instructions));
            instructionsInput.requestFocus();
            return;
        }

        int cookingMinutes = 0;
        if (!timeStr.isEmpty()) {
            try {
                cookingMinutes = Integer.parseInt(timeStr);
            } catch (NumberFormatException ignored) {
                cookingMinutes = 0;
            }
        }

        saveButton.setEnabled(false);
        saveButton.setText(R.string.publishing_button);

        String recipeId = recipesRef.push().getKey();
        if (recipeId == null) {
            saveButton.setEnabled(true);
            saveButton.setText(R.string.publish_button);
            return;
        }

        Recipe recipe = new Recipe(
                title,
                description,
                ingredients,
                instructions,
                selectedCategoryId,
                currentUser.getUid(),
                currentUser.getEmail()
        );
        recipe.setId(recipeId);
        recipe.setCookingTimeMinutes(cookingMinutes);
        recipe.setDifficulty(getSelectedDifficulty());

        recipesRef.child(recipeId).setValue(recipe.toMap())
                .addOnSuccessListener(aVoid -> {
                    if (!isAdded()) return;
                    saveButton.setEnabled(true);
                    saveButton.setText(R.string.publish_button);
                    Toast.makeText(getContext(), R.string.recipe_added, Toast.LENGTH_SHORT).show();
                    clearForm();
                    if (getActivity() instanceof MainActivity) {
                        ((MainActivity) getActivity()).refreshFeed();
                    }
                })
                .addOnFailureListener(e -> {
                    if (!isAdded()) return;
                    saveButton.setEnabled(true);
                    saveButton.setText(R.string.publish_button);
                    if (getView() != null) {
                        Snackbar.make(getView(), getString(R.string.error_fmt, e.getMessage()), Snackbar.LENGTH_SHORT).show();
                    }
                });
    }

    private String getText(TextInputEditText input) {
        return input.getText() != null ? input.getText().toString().trim() : "";
    }

    private void clearForm() {
        titleInput.setText("");
        descriptionInput.setText("");
        cookingTimeInput.setText("");
        ingredientsInput.setText("");
        instructionsInput.setText("");
        difficultyChipGroup.check(R.id.chipAddDiffEasy);
        if (categoryIds != null && categoryIds.length > 0) {
            selectedCategoryId = categoryIds[0];
            categorySpinner.setText(CategoryHelper.getDisplayName(requireContext(), selectedCategoryId), false);
        }
        titleInput.requestFocus();
    }
}
