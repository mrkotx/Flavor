package com.example.Flavor;

import android.content.Context;
import android.os.CountDownTimer;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;

/**
 * Displays a live 45-second cooldown modal when the free AI endpoint reaches its rate limit.
 */
public final class AiRateLimitDialog {

    private AiRateLimitDialog() {}

    public static void show(@NonNull Context context,
                            int remainingSeconds,
                            @Nullable Runnable onOpenSettings,
                            @Nullable Runnable onRetryNow) {
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_ai_rate_limit, null);
        TextView countdownText = view.findViewById(R.id.rateLimitCountdownText);
        MaterialButton settingsBtn = view.findViewById(R.id.rateLimitSettingsButton);
        MaterialButton primaryBtn = view.findViewById(R.id.rateLimitPrimaryButton);

        int initialSeconds = Math.max(1, remainingSeconds);
        countdownText.setText(context.getString(R.string.ai_rate_limit_countdown_fmt, initialSeconds));
        primaryBtn.setText(R.string.ai_rate_limit_got_it);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setView(view)
                .create();

        final boolean[] cooldownFinished = {false};

        CountDownTimer timer = new CountDownTimer(initialSeconds * 1000L, 1000L) {
            @Override
            public void onTick(long millisUntilFinished) {
                int sec = (int) Math.ceil(millisUntilFinished / 1000.0);
                countdownText.setText(context.getString(R.string.ai_rate_limit_countdown_fmt, Math.max(1, sec)));
            }

            @Override
            public void onFinish() {
                cooldownFinished[0] = true;
                countdownText.setText(R.string.ai_rate_limit_ready);
                if (onRetryNow != null) {
                    primaryBtn.setText(R.string.ai_rate_limit_generate_now);
                }
            }
        };

        settingsBtn.setOnClickListener(v -> {
            dialog.dismiss();
            if (onOpenSettings != null) {
                onOpenSettings.run();
            }
        });

        primaryBtn.setOnClickListener(v -> {
            dialog.dismiss();
            if (cooldownFinished[0] && onRetryNow != null) {
                onRetryNow.run();
            }
        });

        dialog.setOnDismissListener(d -> timer.cancel());
        dialog.show();
        timer.start();
    }
}
