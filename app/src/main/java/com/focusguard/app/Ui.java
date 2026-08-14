package com.focusguard.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

final class Ui {
    static final int BRAND = Color.rgb(103, 80, 164);
    static final int BRAND_DARK = Color.rgb(79, 55, 139);
    static final int BRAND_SOFT = Color.rgb(234, 221, 255);
    static final int SURFACE = Color.rgb(255, 249, 255);
    static final int CARD = Color.WHITE;
    static final int TEXT = Color.rgb(29, 27, 32);
    static final int MUTED = Color.rgb(98, 91, 113);
    static final int SUCCESS = Color.rgb(35, 120, 74);
    static final int DANGER = Color.rgb(179, 38, 30);
    static final int DANGER_SOFT = Color.rgb(249, 222, 220);

    private Ui() {}

    static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context context, String value, float sp, int color, boolean bold) {
        TextView text = new TextView(context);
        text.setText(value);
        text.setTextSize(sp);
        text.setTextColor(color);
        text.setLineSpacing(0f, 1.12f);
        if (bold) text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return text;
    }

    static Button button(Context context, String label, int backgroundColor, int textColor) {
        Button button = new Button(context);
        button.setText(label);
        button.setTextSize(15);
        button.setTextColor(textColor);
        button.setAllCaps(false);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setBackgroundTintList(ColorStateList.valueOf(backgroundColor));
        button.setMinHeight(dp(context, 52));
        button.setPadding(dp(context, 16), 0, dp(context, 16), 0);
        return button;
    }

    static LinearLayout card(Context context) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(context, 20), dp(context, 18), dp(context, 20), dp(context, 18));
        GradientDrawable background = new GradientDrawable();
        background.setColor(CARD);
        background.setCornerRadius(dp(context, 24));
        background.setStroke(dp(context, 1), Color.rgb(232, 225, 234));
        card.setBackground(background);
        card.setElevation(dp(context, 2));
        return card;
    }

    static TextView badge(Context context, String label, int backgroundColor, int textColor) {
        TextView badge = text(context, label, 12, textColor, true);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(dp(context, 12), dp(context, 6), dp(context, 12), dp(context, 6));
        GradientDrawable background = new GradientDrawable();
        background.setColor(backgroundColor);
        background.setCornerRadius(dp(context, 99));
        badge.setBackground(background);
        return badge;
    }

    static LinearLayout.LayoutParams matchWrap(Context context, int topMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(context, topMargin);
        return params;
    }

    static LinearLayout.LayoutParams weighted(int weight) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
    }

    static void setVisible(View view, boolean visible) {
        view.setVisibility(visible ? View.VISIBLE : View.GONE);
    }
}
