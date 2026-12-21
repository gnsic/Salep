package com.salep.editor;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Common native view styling. Dimensions passed to the helpers are in dp. */
class Ui {
    static final int BG = 0xff101113, PANEL = 0xff191b1e, CONTROL = 0xff282b2f,
            LINE = 0xff313438, INK = 0xff11160b, TEXT = 0xfff6f7f8, MUTED = 0xffafb4ba,
            ACCENT = 0xffbef264, TINT = 0xff2c3822, RED = 0xffff918b;
    static final int MATCH = MATCH_PARENT, WRAP = WRAP_CONTENT;
    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    final Context context;
    final float density;

    Ui(Context context) {
        this.context = context;
        density = context.getResources().getDisplayMetrics().density;
    }

    static String time(long ms) { return clock(ms, false); }
    static String exact(long ms) { return clock(ms, true); }

    private static String clock(long ms, boolean precise) {
        long seconds = Math.max(ms, 0) / 1000;
        StringBuilder text = new StringBuilder(12);
        if (seconds >= 3600) text.append(seconds / 3600).append(':');
        twoDigits(text, seconds / 60 % 60);
        twoDigits(text.append(':'), seconds % 60);
        if (precise) twoDigits(text.append('.'), Math.max(ms, 0) / 10 % 100);
        return text.toString();
    }

    private static void twoDigits(StringBuilder text, long value) {
        if (value < 10) text.append('0');
        text.append(value);
    }

    static String speed(int value) {
        return (value % 100 == 0 ? String.valueOf(value / 100)
                : String.valueOf(value / 100f).replace('.', ',')) + "×";
    }

    int dp(float size) { return Math.round(size * density); }
    private int size(int value) { return value < 0 ? value : dp(value); }

    GradientDrawable solid(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    Drawable ripple(int color, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(color == ACCENT ? 0x25000000 : 0x26ffffff),
                solid(color, radius), solid(Color.WHITE, radius));
    }

    <T extends View> T tap(T v, int color, int radius, Runnable action) {
        v.setBackground(ripple(color, radius));
        v.setOnClickListener(x -> action.run());
        v.setFocusable(true);
        return v;
    }

    void enabled(View v, boolean enabled) {
        v.setEnabled(enabled);
        v.setAlpha(enabled ? 1f : .35f);
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(context);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(context);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    <T extends View> T add(ViewGroup parent, T child, int width, int height) {
        parent.addView(child, size(width), size(height));
        return child;
    }

    <T extends View> T layer(FrameLayout parent, T child, int w, int h, int gravity) {
        parent.addView(child, new FrameLayout.LayoutParams(size(w), size(h), gravity));
        return child;
    }

    <T extends View> T weight(LinearLayout parent, T child, int otherDimension) {
        boolean row = parent.getOrientation() == LinearLayout.HORIZONTAL;
        parent.addView(child, new LinearLayout.LayoutParams(
                row ? 0 : size(otherDimension), row ? size(otherDimension) : 0, 1f));
        return child;
    }

    void space(LinearLayout parent, int amount) {
        add(parent, new View(context), amount, amount);
    }

    void pad(View v, int x, int y) { v.setPadding(dp(x), dp(y), dp(x), dp(y)); }

    void line(LinearLayout parent) {
        View line = new View(context);
        line.setBackgroundColor(LINE);
        parent.addView(line, MATCH, 1);
    }

    TextView label(String text, float sp, int color, boolean medium) {
        TextView t = new TextView(context);
        t.setText(text);
        t.setTextColor(color);
        t.setTextSize(sp);
        t.setTypeface(medium ? MEDIUM : Typeface.DEFAULT);
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setSingleLine(true);
        t.setHorizontallyScrolling(false);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    TextView body(String message) {
        TextView t = label(message, 14, MUTED, false);
        t.setSingleLine(false);
        t.setLineSpacing(dp(4), 1f);
        return t;
    }

    TextView button(String text, int background, int color, Runnable action) {
        TextView t = label(text, 14, color, true);
        t.setGravity(Gravity.CENTER);
        pad(t, 8, 0);
        return tap(t, background, 11, action);
    }

    TextView primary(String text, int icon, Runnable action) {
        TextView t = button(text, ACCENT, INK, action);
        t.setTextSize(16);
        if (icon != 0) decorate(t, icon, INK, 22);
        return t;
    }

    void decorate(TextView text, int resource, int color, int iconSize) {
        Drawable icon = context.getDrawable(resource).mutate();
        icon.setTint(color);
        icon.setBounds(0, 0, dp(iconSize), dp(iconSize));
        text.setCompoundDrawablePadding(dp(7));
        text.setCompoundDrawables(icon, null, null, null);
    }

    ImageView image(int resource, int color) {
        ImageView v = new ImageView(context);
        v.setImageResource(resource);
        v.setColorFilter(color);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return v;
    }

    ImageView icon(int resource, String description, int color, Runnable action) {
        ImageView v = image(resource, color);
        v.setContentDescription(description);
        v.setTooltipText(description);
        pad(v, 11, 11);
        return tap(v, Color.TRANSPARENT, 10, action);
    }

    LinearLayout tool(int resource, String title, Runnable action) {
        LinearLayout l = column();
        l.setGravity(Gravity.CENTER);
        add(l, image(resource, TEXT), 23, 23);
        space(l, 6);
        TextView t = label(title, 12, TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setAutoSizeTextTypeUniformWithConfiguration(9, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        add(l, t, MATCH, 18);
        return tap(l, Color.TRANSPARENT, 12, action);
    }

    LinearLayout choices(String[] labels, int index, java.util.function.IntConsumer onSelect) {
        LinearLayout buttons = row();
        for (int i = 0; i < labels.length; i++) {
            final int choice = i;
            if (i > 0) space(buttons, 5);
            TextView t = button(labels[i], CONTROL, TEXT, () -> {
                if (buttons.getChildAt(choice * 2).isSelected()) return;
                markChoice(buttons, choice);
                onSelect.accept(choice);
            });
            pad(t, 3, 0);
            t.setAutoSizeTextTypeUniformWithConfiguration(10, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
            weight(buttons, t, MATCH);
        }
        markChoice(buttons, index);
        return buttons;
    }

    void markChoice(LinearLayout buttons, int selected) {
        for (int i = 0; i < buttons.getChildCount(); i += 2) {
            TextView t = (TextView) buttons.getChildAt(i);
            boolean active = i / 2 == selected;
            t.setSelected(active);
            t.setTextColor(active ? ACCENT : TEXT);
            t.setBackground(ripple(active ? TINT : CONTROL, 10));
        }
    }

    final class Sheet extends Dialog {
        final LinearLayout content = column();
        final ScrollView scroll = new ScrollView(context);

        Sheet(String title) {
            super(context, android.R.style.Theme_Material_Dialog_NoActionBar);
            requestWindowFeature(Window.FEATURE_NO_TITLE);
            Window w = getWindow();
            w.setBackgroundDrawableResource(android.R.color.transparent);
            w.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(.55f);
            w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            scroll.setFillViewport(false);
            scroll.setVerticalScrollBarEnabled(false);
            GradientDrawable background = solid(PANEL, 0);
            float r = dp(24);
            background.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
            scroll.setBackground(background);
            add(scroll, content, MATCH, WRAP);
            content.setPadding(dp(20), dp(12), dp(20), dp(22));
            TextView head = label(title, 20, TEXT, true);
            add(content, head, MATCH, 52);
            setContentView(scroll);
            setCanceledOnTouchOutside(true);
        }

        TextView option(int resource, String text, int color, Runnable action) {
            TextView v = button(text, Color.TRANSPARENT, color, () -> {
                dismiss();
                action.run();
            });
            v.setGravity(Gravity.CENTER_VERTICAL);
            v.setTextSize(16);
            decorate(v, resource, color, 21);
            v.setCompoundDrawablePadding(dp(14));
            return add(content, v, MATCH, 52);
        }

        // Let the system recycle long lists. The actions scroll with the items on short screens.
        void items(ListAdapter adapter) {
            scroll.removeView(content);
            content.setPadding(dp(20), dp(12), dp(20), dp(6));
            ListView list = new ListView(context);
            list.setBackground(scroll.getBackground());
            list.setDivider(null);
            list.setPadding(0, 0, 0, dp(18));
            list.addHeaderView(content, null, false);
            list.setAdapter(adapter);
            setContentView(list);
        }

        @Override public void show() {
            super.show();
            int width = context.getResources().getDisplayMetrics().widthPixels;
            getWindow().setLayout(Math.min(width, dp(540)), WRAP);
        }
    }
}
