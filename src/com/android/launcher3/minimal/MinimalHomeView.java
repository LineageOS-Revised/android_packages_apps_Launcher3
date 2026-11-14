/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.launcher3.minimal;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

import static com.android.launcher3.Utilities.dpToPx;
import static com.android.launcher3.allapps.BaseAllAppsAdapter.VIEW_TYPE_ICON;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Chronometer;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextClock;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.android.launcher3.ConstantItem;
import com.android.launcher3.Insettable;
import com.android.launcher3.Launcher;
import com.android.launcher3.LauncherPrefChangeListener;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.R;
import com.android.launcher3.SecondaryDropTarget;
import com.android.launcher3.allapps.AllAppsStore;
import com.android.launcher3.allapps.BaseAllAppsAdapter.AdapterItem;
import com.android.launcher3.model.data.AppInfo;
import com.android.launcher3.pm.UserCache;
import com.android.launcher3.quickspace.QuickspaceController;
import com.android.launcher3.quickspace.receivers.QuickSpaceActionReceiver;
import com.android.launcher3.touch.ItemClickHandler;
import com.android.launcher3.util.ComponentKey;
import com.android.launcher3.util.PackageManagerHelper;
import com.android.launcher3.util.Themes;
import com.android.launcher3.util.UserIconInfo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

@SuppressLint("ViewConstructor")
public class MinimalHomeView extends FrameLayout implements Insettable,
        AllAppsStore.OnUpdateListener, QuickspaceController.OnDataListener,
        LauncherPrefChangeListener {

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_SECTION = 1;
    private static final int TYPE_APP = 2;

    private final Launcher mLauncher;
    private final QuickspaceController mWeather;
    private final int mColor;
    private final List<Object> mItems = new ArrayList<>();
    private final List<String> mSections = new ArrayList<>();
    private final RecyclerView mList;
    private final LinearLayoutManager mLayoutManager;
    private final Strip mStrip;
    private final TextView mBubble;
    private final Rect mInsets = new Rect();
    private final PointF mTouch = new PointF();
    private TextClock mClock;
    private TextClock mDate;
    private View mWeatherRow;
    private LinearLayout mPinned;
    private LinearLayout mTodos;
    private Chronometer mFocus;
    private ImageView mWeatherIcon;
    private TextView mWeatherText;

    public MinimalHomeView(Launcher launcher) {
        super(launcher);
        mLauncher = launcher;
        mWeather = new QuickspaceController(launcher, LauncherPrefs.MINIMAL_HOME_WEATHER);
        mColor = Themes.getAttrBoolean(launcher, R.attr.isWorkspaceDarkText)
                ? Color.BLACK : Color.WHITE;
        mItems.add(TYPE_HEADER);

        mLayoutManager = new LinearLayoutManager(launcher);
        mList = new RecyclerView(launcher) {
            @Override
            protected boolean drawChild(@NonNull Canvas canvas, View child, long time) {
                if (getChildAdapterPosition(child) == 0) {
                    return super.drawChild(canvas, child, time);
                }
                float center = getHeight() / 2f;
                float y = child.getY() + child.getHeight() / 2f;
                float d = Math.min(1, Math.abs(y - center) / center);
                float scale = 1.1f - 0.3f * d * d;
                int save = canvas.save();
                canvas.scale(scale, scale, child.getLeft(), y);
                boolean result = super.drawChild(canvas, child, time);
                canvas.restoreToCount(save);
                return result;
            }
        };
        mList.setLayoutManager(mLayoutManager);
        mList.setItemAnimator(null);
        mList.setAdapter(new Adapter());
        addView(mList, MATCH_PARENT, MATCH_PARENT);

        mStrip = new Strip(launcher);
        addView(mStrip, new LayoutParams(dpToPx(32), MATCH_PARENT, Gravity.END));

        mBubble = text(56, Typeface.DEFAULT_BOLD);
        mBubble.setAlpha(0);
        addView(mBubble, new LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER));
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) mTouch.set(ev.getX(), ev.getY());
        return super.dispatchTouchEvent(ev);
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    public boolean isScrolledToTop() {
        return !mList.canScrollVertically(-1);
    }

    @Override
    public void setInsets(Rect insets) {
        if (mInsets.equals(insets)) return;
        mInsets.set(insets);
        mList.setPadding(insets.left + dpToPx(32), insets.top,
                insets.right + dpToPx(48), insets.bottom);
        LayoutParams lp = (LayoutParams) mStrip.getLayoutParams();
        lp.setMargins(0, insets.top + dpToPx(48), insets.right, insets.bottom + dpToPx(48));
        requestLayout();
        post(() -> mList.getAdapter().notifyItemChanged(0));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        post(() -> mList.getAdapter().notifyItemChanged(0));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mLauncher.getActivityComponent().getAppsStore().addUpdateListener(this);
        LauncherPrefs.get(getContext()).addListener(this, LauncherPrefs.MINIMAL_HOME_CLOCK,
                LauncherPrefs.MINIMAL_HOME_WEATHER, LauncherPrefs.MINIMAL_HOME_TODOS,
                LauncherPrefs.MINIMAL_HOME_PINNED, LauncherPrefs.MINIMAL_HOME_FOCUS_END);
        mWeather.addListener(this);
        onAppsUpdated();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        mLauncher.getActivityComponent().getAppsStore().removeUpdateListener(this);
        LauncherPrefs.get(getContext()).removeListener(this, LauncherPrefs.MINIMAL_HOME_CLOCK,
                LauncherPrefs.MINIMAL_HOME_WEATHER, LauncherPrefs.MINIMAL_HOME_TODOS,
                LauncherPrefs.MINIMAL_HOME_PINNED, LauncherPrefs.MINIMAL_HOME_FOCUS_END);
        mWeather.removeListener(this);
    }

    @Override
    public void onAppsUpdated() {
        mItems.subList(1, mItems.size()).clear();
        mSections.clear();
        for (AdapterItem item : mLauncher.getAppsView().getPersonalAppList().getAdapterItems()) {
            if (item.viewType != VIEW_TYPE_ICON || item.itemInfo == null) continue;
            String section = item.itemInfo.sectionName;
            if (!mSections.contains(section)) {
                mSections.add(section);
                mItems.add(section);
            }
            mItems.add(item.itemInfo);
        }
        mStrip.invalidate();
        mList.getAdapter().notifyDataSetChanged();
        bindLists();
    }

    @Override
    public void onPrefChanged(String key) {
        if (LauncherPrefs.MINIMAL_HOME_WEATHER.getSharedPrefKey().equals(key)) {
            mWeather.onPrefsChanged();
        }
        onDataUpdated();
        bindLists();
    }

    @Override
    public void onDataUpdated() {
        if (mClock == null) return;
        int clock = LauncherPrefs.MINIMAL_HOME_CLOCK.get(getContext()) ? VISIBLE : GONE;
        mClock.setVisibility(clock);
        mDate.setVisibility(clock);
        String temp = mWeather.isWeatherAvailable() ? mWeather.getWeatherTemp() : null;
        mWeatherRow.setVisibility(TextUtils.isEmpty(temp) ? GONE : VISIBLE);
        mWeatherText.setText(temp);
        mWeatherIcon.setImageDrawable(mWeather.getWeatherIcon());
    }

    private void bindLists() {
        if (mTodos == null) return;
        mPinned.removeAllViews();
        AllAppsStore store = mLauncher.getActivityComponent().getAppsStore();
        for (String key : getList(LauncherPrefs.MINIMAL_HOME_PINNED)) {
            ComponentKey componentKey = ComponentKey.fromString(key);
            AppInfo info = componentKey == null ? null : store.getApp(componentKey);
            if (info == null) continue;
            TextView row = appRow();
            row.setTextSize(20);
            row.setPadding(0, dpToPx(6), 0, dpToPx(6));
            bindApp(row, info);
            mPinned.addView(row);
        }
        mPinned.setVisibility(mPinned.getChildCount() > 0 ? VISIBLE : GONE);

        boolean focus = LauncherPrefs.MINIMAL_HOME_FOCUS.get(getContext());
        boolean showTodos = LauncherPrefs.MINIMAL_HOME_TODO.get(getContext());
        mTodos.removeAllViews();
        mTodos.setVisibility(focus || showTodos ? VISIBLE : GONE);
        if (focus) {
            bindFocus();
            mTodos.addView(mFocus);
        }
        if (!showTodos) return;
        List<String> todos = getList(LauncherPrefs.MINIMAL_HOME_TODOS);
        for (String todo : todos) {
            TextView row = text(18, Typeface.DEFAULT);
            row.setText("○  " + todo);
            row.setPadding(0, dpToPx(6), 0, dpToPx(6));
            row.setBackground(Themes.getAttrDrawable(getContext(),
                    android.R.attr.selectableItemBackground));
            row.setOnClickListener(v -> {
                v.setOnClickListener(null);
                row.setPaintFlags(row.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                row.animate().alpha(0).translationX(dpToPx(24)).setStartDelay(250)
                        .withEndAction(() -> {
                            todos.remove(todo);
                            putList(LauncherPrefs.MINIMAL_HOME_TODOS, todos);
                        });
            });
            mTodos.addView(row);
        }
        TextView add = text(18, Typeface.DEFAULT);
        add.setText(R.string.minimal_home_todo_add);
        add.setAlpha(0.6f);
        add.setPadding(0, dpToPx(6), 0, dpToPx(6));
        add.setOnClickListener(v -> showAddTodo(todos));
        mTodos.addView(add);
    }

    private void bindFocus() {
        long end = LauncherPrefs.MINIMAL_HOME_FOCUS_END.get(getContext());
        long remaining = end - System.currentTimeMillis();
        mFocus.setAlpha(end == 0 ? 0.6f : 1);
        if (end != 0 && remaining > 0) {
            mFocus.setBase(SystemClock.elapsedRealtime() + remaining);
            mFocus.start();
        } else {
            mFocus.stop();
            mFocus.setText(end == 0
                    ? R.string.minimal_home_focus : R.string.minimal_home_focus_done);
        }
    }

    private void onFocusClick(View v) {
        long end = LauncherPrefs.MINIMAL_HOME_FOCUS_END.get(getContext());
        if (end != 0 && end <= System.currentTimeMillis()) {
            LauncherPrefs.get(getContext()).put(LauncherPrefs.MINIMAL_HOME_FOCUS_END, 0L);
            return;
        }
        PopupMenu menu = new PopupMenu(getContext(), v);
        if (end != 0) {
            menu.getMenu().add(0, 0, 0, R.string.minimal_home_focus_stop);
        } else {
            for (int minutes : new int[] {15, 30, 45, 60}) {
                menu.getMenu().add(0, minutes, minutes,
                        getContext().getString(R.string.minimal_home_focus_minutes, minutes));
            }
        }
        menu.setOnMenuItemClickListener(item -> {
            LauncherPrefs.get(getContext()).put(LauncherPrefs.MINIMAL_HOME_FOCUS_END,
                    item.getItemId() == 0 ? 0L
                            : System.currentTimeMillis() + item.getItemId() * 60_000L);
            return true;
        });
        menu.show();
    }

    private List<String> getList(ConstantItem<String> item) {
        String saved = item.get(getContext());
        return saved.isEmpty() ? new ArrayList<>()
                : new ArrayList<>(Arrays.asList(saved.split("\n")));
    }

    private void putList(ConstantItem<String> item, List<String> list) {
        LauncherPrefs.get(getContext()).put(item, String.join("\n", list));
    }

    @SuppressLint("ClickableViewAccessibility")
    private TextView appRow() {
        TextView row = text(22, Typeface.DEFAULT);
        row.setPadding(0, dpToPx(10), 0, dpToPx(4));
        row.setSingleLine();
        row.setEllipsize(TextUtils.TruncateAt.END);
        row.setBackground(Themes.getAttrDrawable(getContext(),
                android.R.attr.selectableItemBackground));
        row.setOnClickListener(ItemClickHandler.INSTANCE);
        row.setOnLongClickListener(this::showMenu);
        row.setPivotX(0);
        row.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                v.setPivotY(v.getHeight() / 2f));
        row.setOnTouchListener((v, ev) -> {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_UP
                    || action == MotionEvent.ACTION_CANCEL) {
                boolean down = action == MotionEvent.ACTION_DOWN;
                float scale = down ? 1.12f : 1;
                v.animate().scaleX(scale).scaleY(scale).setDuration(150)
                        .setStartDelay(down ? 0 : 150);
            }
            return false;
        });
        return row;
    }

    private void bindApp(TextView row, AppInfo info) {
        UserIconInfo user = UserCache.INSTANCE.get(getContext()).getUserInfo(info.user);
        row.setText(user.isCloned()
                ? getContext().getString(R.string.minimal_home_clone, info.title)
                : user.isSandbox()
                ? getContext().getString(R.string.minimal_home_sandbox, info.title)
                : info.title);
        row.setTag(info);
    }

    private void showAddTodo(List<String> todos) {
        EditText input = new EditText(getContext());
        input.setSingleLine();
        AlertDialog dialog = new AlertDialog.Builder(getContext())
                .setTitle(R.string.minimal_home_todo_add)
                .setPositiveButton(android.R.string.ok, (d, which) -> {
                    String todo = input.getText().toString().trim();
                    if (todo.isEmpty()) return;
                    todos.add(todo);
                    putList(LauncherPrefs.MINIMAL_HOME_TODOS, todos);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        dialog.setView(input, dpToPx(24), dpToPx(8), dpToPx(24), 0);
        dialog.getWindow().setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        dialog.show();
        input.requestFocus();
    }

    private void onSection(String section) {
        float scale = section == null ? 0.5f : 1;
        mBubble.animate().alpha(section == null ? 0 : 1).scaleX(scale).scaleY(scale)
                .setDuration(150);
        if (section == null) return;
        mBubble.setText(section);
        mLayoutManager.scrollToPositionWithOffset(mItems.indexOf(section), 0);
    }

    private TextView text(float sp, Typeface typeface) {
        return text(new TextView(getContext()), sp, typeface);
    }

    private <T extends TextView> T text(T view, float sp, Typeface typeface) {
        view.setTextSize(sp);
        view.setTypeface(typeface);
        view.setTextColor(mColor);
        view.setShadowLayer(dpToPx(2), 0, 0, mColor == Color.WHITE ? 0x66000000 : 0);
        return view;
    }

    private View createHeader() {
        Context context = getContext();
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER);
        header.setOnLongClickListener(v -> {
            mLauncher.showDefaultOptions(mTouch.x, mTouch.y);
            return true;
        });

        mClock = text(new TextClock(context), 72, Typeface.create("sans-serif-light",
                Typeface.NORMAL));
        mClock.setFormat12Hour("h:mm");
        mClock.setFormat24Hour("HH:mm");
        mClock.setSingleLine();
        mClock.setIncludeFontPadding(false);
        mClock.setOnClickListener(QuickSpaceActionReceiver.getCalendarAction());
        header.addView(mClock);

        String datePattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEMMMMd");
        mDate = text(new TextClock(context), 18, Typeface.DEFAULT);
        mDate.setFormat12Hour(datePattern);
        mDate.setFormat24Hour(datePattern);
        mDate.setOnClickListener(QuickSpaceActionReceiver.getCalendarAction());
        header.addView(mDate);

        LinearLayout weather = new LinearLayout(context);
        weather.setGravity(Gravity.CENTER_VERTICAL);
        weather.setPadding(0, dpToPx(4), 0, 0);
        weather.setOnClickListener(QuickSpaceActionReceiver.getWeatherAction());
        mWeatherIcon = new ImageView(context);
        weather.addView(mWeatherIcon, dpToPx(18), dpToPx(18));
        mWeatherText = text(18, Typeface.DEFAULT);
        mWeatherText.setPadding(dpToPx(8), 0, 0, 0);
        weather.addView(mWeatherText);
        header.addView(weather);
        mWeatherRow = weather;

        mPinned = new LinearLayout(context);
        mPinned.setOrientation(LinearLayout.VERTICAL);
        mPinned.setPadding(0, dpToPx(12), 0, 0);
        header.addView(mPinned);

        mFocus = text(new Chronometer(context), 18, Typeface.DEFAULT);
        mFocus.setCountDown(true);
        mFocus.setFormat(context.getString(R.string.minimal_home_focus_running));
        mFocus.setPadding(0, dpToPx(6), 0, dpToPx(6));
        mFocus.setBackground(Themes.getAttrDrawable(context,
                android.R.attr.selectableItemBackground));
        mFocus.setOnClickListener(this::onFocusClick);
        mFocus.setOnChronometerTickListener(c -> {
            if (SystemClock.elapsedRealtime() < c.getBase()) return;
            c.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
            bindLists();
        });

        mTodos = new LinearLayout(context);
        mTodos.setOrientation(LinearLayout.VERTICAL);
        mTodos.setPadding(0, dpToPx(12), 0, 0);
        header.addView(mTodos);

        onDataUpdated();
        bindLists();
        return header;
    }

    private boolean showMenu(View v) {
        AppInfo info = (AppInfo) v.getTag();
        Context context = getContext();
        PopupMenu menu = new PopupMenu(context, v);
        menu.getMenu().add(0, 0, 0, R.string.app_info_drop_target_label);
        menu.getMenu().add(0, 1, 1, R.string.uninstall_drop_target_label);
        List<String> pinned = getList(LauncherPrefs.MINIMAL_HOME_PINNED);
        String key = info.getComponentKey().toString();
        menu.getMenu().add(0, 2, 2, pinned.contains(key)
                ? R.string.minimal_home_unpin : R.string.minimal_home_pin);
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 0) {
                PackageManagerHelper.startDetailsActivityForInfo(context, info, null, null);
            } else if (item.getItemId() == 2) {
                if (!pinned.remove(key)) pinned.add(key);
                putList(LauncherPrefs.MINIMAL_HOME_PINNED, pinned);
            } else {
                SecondaryDropTarget.performUninstall(context,
                        SecondaryDropTarget.getUninstallTarget(context, info), info);
            }
            return true;
        });
        menu.show();
        return true;
    }

    private class Adapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        @Override
        public int getItemCount() {
            return mItems.size();
        }

        @Override
        public int getItemViewType(int position) {
            Object item = mItems.get(position);
            return item instanceof AppInfo ? TYPE_APP
                    : item instanceof String ? TYPE_SECTION : TYPE_HEADER;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            View view;
            if (type == TYPE_HEADER) {
                view = createHeader();
            } else if (type == TYPE_APP) {
                view = appRow();
            } else {
                TextView row = text(14, Typeface.DEFAULT);
                row.setPadding(0, dpToPx(16), 0, dpToPx(4));
                row.setAlpha(0.6f);
                view = row;
            }
            view.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            return new RecyclerView.ViewHolder(view) { };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Object item = mItems.get(position);
            if (item instanceof AppInfo info) {
                bindApp((TextView) holder.itemView, info);
            } else if (item instanceof String section) {
                ((TextView) holder.itemView).setText(section);
            } else {
                int height = mList.getHeight() - mList.getPaddingTop()
                        - mList.getPaddingBottom();
                holder.itemView.getLayoutParams().height = height > 0 ? height : WRAP_CONTENT;
            }
        }
    }

    private class Strip extends View {

        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Strip(Context context) {
            super(context);
            mPaint.setColor(mColor);
            mPaint.setTextAlign(Paint.Align.CENTER);
            mPaint.setTextSize(dpToPx(12));
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            if (mSections.isEmpty()) return;
            float step = step();
            float offset = top(step) + step / 2 - (mPaint.descent() + mPaint.ascent()) / 2;
            for (int i = 0; i < mSections.size(); i++) {
                canvas.drawText(mSections.get(i), getWidth() / 2f, step * i + offset, mPaint);
            }
        }

        private float step() {
            return Math.min((float) getHeight() / mSections.size(), dpToPx(22));
        }

        private float top(float step) {
            return (getHeight() - step * mSections.size()) / 2;
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (mSections.isEmpty()) return false;
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                onSection(null);
                return true;
            }
            getParent().requestDisallowInterceptTouchEvent(true);
            float step = step();
            int i = (int) Math.floor((ev.getY() - top(step)) / step);
            onSection(mSections.get(Math.max(0, Math.min(i, mSections.size() - 1))));
            return true;
        }
    }
}
