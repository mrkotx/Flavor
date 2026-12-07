package com.example.Flavor;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.view.animation.LayoutAnimationController;
import android.view.animation.OvershootInterpolator;

import androidx.recyclerview.widget.RecyclerView;

/**
 * Provides tactile micro-interactions, heart bounces, and staggered list entrance animations.
 */
public final class AnimationHelper {

    private AnimationHelper() {}

    public static void animateHeartButton(View heartView) {
        if (heartView == null) return;
        Context ctx = heartView.getContext();
        if (!AppPreferences.isAnimationsEnabled(ctx)) return;

        heartView.animate().cancel();
        heartView.setScaleX(0.6f);
        heartView.setScaleY(0.6f);
        heartView.animate()
                .scaleX(1.28f)
                .scaleY(1.28f)
                .setDuration(140)
                .setInterpolator(new OvershootInterpolator(2.2f))
                .withEndAction(() -> heartView.animate()
                        .scaleX(1.0f)
                        .scaleY(1.0f)
                        .setDuration(120)
                        .start())
                .start();
    }

    public static void animateDoubleTapHeart(View overlayHeart) {
        if (overlayHeart == null) return;
        Context ctx = overlayHeart.getContext();
        if (!AppPreferences.isAnimationsEnabled(ctx)) return;

        overlayHeart.animate().cancel();
        overlayHeart.setVisibility(View.VISIBLE);
        overlayHeart.setAlpha(0f);
        overlayHeart.setScaleX(0.3f);
        overlayHeart.setScaleY(0.3f);

        overlayHeart.animate()
                .alpha(0.95f)
                .scaleX(1.2f)
                .scaleY(1.2f)
                .setDuration(180)
                .setInterpolator(new OvershootInterpolator(2.0f))
                .withEndAction(() -> overlayHeart.animate()
                        .alpha(0f)
                        .scaleX(0.95f)
                        .scaleY(0.95f)
                        .setStartDelay(220)
                        .setDuration(220)
                        .setListener(new AnimatorListenerAdapter() {
                            @Override
                            public void onAnimationEnd(Animator animation) {
                                overlayHeart.setVisibility(View.GONE);
                                overlayHeart.animate().setListener(null);
                            }
                        })
                        .start())
                .start();
    }

    @SuppressLint("ClickableViewAccessibility")
    public static void attachPressScale(View view) {
        if (view == null) return;
        view.setOnTouchListener((v, event) -> {
            if (!AppPreferences.isAnimationsEnabled(v.getContext())) {
                return false;
            }
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(130).start();
            }
            return false;
        });
    }

    public static void runLayoutAnimation(RecyclerView recyclerView) {
        if (recyclerView == null || recyclerView.getContext() == null) return;
        if (!AppPreferences.isAnimationsEnabled(recyclerView.getContext())) {
            recyclerView.setLayoutAnimation(null);
            return;
        }
        LayoutAnimationController controller = AnimationUtils.loadLayoutAnimation(
                recyclerView.getContext(), R.anim.layout_anim_fall_down);
        recyclerView.setLayoutAnimation(controller);
        recyclerView.scheduleLayoutAnimation();
    }

    public static ObjectAnimator startPulse(View view) {
        if (view == null) return null;
        if (!AppPreferences.isAnimationsEnabled(view.getContext())) return null;
        PropertyValuesHolder alpha = PropertyValuesHolder.ofFloat(View.ALPHA, 1.0f, 0.5f);
        PropertyValuesHolder scaleX = PropertyValuesHolder.ofFloat(View.SCALE_X, 1.0f, 0.985f);
        PropertyValuesHolder scaleY = PropertyValuesHolder.ofFloat(View.SCALE_Y, 1.0f, 0.985f);
        ObjectAnimator animator = ObjectAnimator.ofPropertyValuesHolder(view, alpha, scaleX, scaleY);
        animator.setDuration(750);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setRepeatMode(ValueAnimator.REVERSE);
        animator.start();
        return animator;
    }
}
