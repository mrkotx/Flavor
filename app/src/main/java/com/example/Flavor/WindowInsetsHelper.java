package com.example.Flavor;

import android.app.Dialog;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

/**
 * Handles system bar and IME (soft keyboard) window insets consistently across
 * activities, AlertDialogs, and BottomSheetDialogs so focused inputs stay visible.
 */
public final class WindowInsetsHelper {

    public interface OnImeVisibilityChangedListener {
        void onImeVisibilityChanged(boolean visible);
    }

    private WindowInsetsHelper() {}

    public static void applyActivityInsets(@NonNull View rootView,
                                           @Nullable OnImeVisibilityChangedListener listener) {
        ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            boolean imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime()) && ime.bottom > bars.bottom;

            v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));

            if (listener != null) {
                listener.onImeVisibilityChanged(imeVisible);
            }
            if (imeVisible) {
                v.post(() -> scrollFocusedInputIntoView(v));
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(rootView);
    }

    @SuppressWarnings("deprecation")
    public static void configureDialogForKeyboard(@NonNull Dialog dialog) {
        Window window = dialog.getWindow();
        if (window == null) return;

        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        View decorView = window.getDecorView();
        View contentView = window.findViewById(android.R.id.content);
        View targetView = contentView != null ? contentView : decorView;

        final int baseLeft = targetView.getPaddingLeft();
        final int baseTop = targetView.getPaddingTop();
        final int baseRight = targetView.getPaddingRight();
        final int baseBottom = targetView.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(decorView, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            boolean imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime()) && ime.bottom > bars.bottom;

            targetView.setPadding(
                    baseLeft + bars.left,
                    baseTop + bars.top,
                    baseRight + bars.right,
                    baseBottom + Math.max(bars.bottom, ime.bottom)
            );

            if (imeVisible) {
                targetView.post(() -> scrollFocusedInputIntoView(targetView));
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(decorView);
    }

    public static void configureBottomSheet(@NonNull BottomSheetDialog sheet,
                                            @NonNull View sheetContentView) {
        final int baseLeft = sheetContentView.getPaddingLeft();
        final int baseTop = sheetContentView.getPaddingTop();
        final int baseRight = sheetContentView.getPaddingRight();
        final int baseBottom = sheetContentView.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(sheetContentView, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(baseLeft, baseTop, baseRight, baseBottom + Math.max(bars.bottom, ime.bottom));
            if (insets.isVisible(WindowInsetsCompat.Type.ime())) {
                v.post(() -> scrollFocusedInputIntoView(v));
            }
            return insets;
        });

        sheet.setOnShowListener(d -> {
            BottomSheetBehavior<?> behavior = sheet.getBehavior();
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            behavior.setSkipCollapsed(true);
            ViewCompat.requestApplyInsets(sheetContentView);
        });
    }

    public static void scrollFocusedInputIntoView(@Nullable View root) {
        if (root == null) return;
        View focused = root.findFocus();
        if (focused == null && root instanceof ViewGroup) {
            focused = findFocusedEditText((ViewGroup) root);
        }
        if (focused != null) {
            Rect rect = new Rect(0, 0, focused.getWidth(), focused.getHeight());
            focused.requestRectangleOnScreen(rect, false);
        }
    }

    @Nullable
    private static View findFocusedEditText(@NonNull ViewGroup parent) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child instanceof EditText && child.hasFocus()) {
                return child;
            }
            if (child instanceof ViewGroup) {
                View found = findFocusedEditText((ViewGroup) child);
                if (found != null) return found;
            }
        }
        return null;
    }
}
