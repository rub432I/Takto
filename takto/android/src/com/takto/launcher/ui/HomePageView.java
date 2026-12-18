package com.takto.launcher.ui;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import com.takto.launcher.util.UiUtils;

/**
 * HomePageView: Unified Center Home Page.
 * Keeps the live Thread stream anchored at the top half (scrollable, weight=1)
 * while anchoring curated App Drawers at the bottom edge growing upward for thumb access.
 */
public class HomePageView extends LinearLayout {

    private final InternalThreadView threadView;
    private final AppDrawerView curatedDrawerView;

    public HomePageView(Context context, InternalThreadView threadView, AppDrawerView curatedDrawerView) {
        super(context);
        this.threadView = threadView;
        this.curatedDrawerView = curatedDrawerView;
        init();
    }

    private void init() {
        setOrientation(VERTICAL);
        setBackgroundColor(Theme.BG);

        LayoutParams threadLp = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
        addView(threadView, threadLp);

        LayoutParams drawerLp = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addView(curatedDrawerView, drawerLp);
    }

    public void applyBottomInset(int bottomPadPx) {
        curatedDrawerView.setPadding(0, 0, 0, bottomPadPx);
        curatedDrawerView.setClipToPadding(false);
        threadView.setPadding(0, 0, 0, UiUtils.dpToPx(getContext(), 8));
    }

    public InternalThreadView getThreadView() {
        return threadView;
    }

    public AppDrawerView getCuratedDrawerView() {
        return curatedDrawerView;
    }
}
