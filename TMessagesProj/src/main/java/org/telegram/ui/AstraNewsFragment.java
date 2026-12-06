package org.telegram.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;
import org.telegram.messenger.LiteMode;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.ActionBar.ThemeDescription;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ViewPagerFixed;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.RenderNodeWithHash;
import org.telegram.ui.Components.blur3.capture.IBlur3Capture;
import org.telegram.ui.Components.blur3.source.BlurredBackgroundSourceColor;
import org.telegram.ui.Components.blur3.source.BlurredBackgroundSourceRenderNode;
import org.telegram.ui.Components.chat.ViewPositionWatcher;
import java.util.ArrayList;

public abstract class AstraNewsFragment extends BaseFragment {
    protected ActionBar simpleActionBar;
    private NewsGlass newsGlass;

    @Override public ActionBar createActionBar(Context context) {
        simpleActionBar = super.createActionBar(context);
        return simpleActionBar;
    }

    protected NewsGlass getBaseSimpleGlass() {
        if (newsGlass == null) newsGlass = new NewsGlass();
        return newsGlass;
    }

    protected boolean useSimpleActionBar() { return true; }
    public boolean clipsScrimUnderOccluders() { return true; }
    public void onParentTabAppear() {}
    public BlurredBackgroundSourceRenderNode getFrostedGlassSource() { return getBaseSimpleGlass().getFrostedGlassSource(); }

    public void onThemeColorsChanged() {
        if (newsGlass != null) newsGlass.color.setColor(getThemedColor(Theme.key_windowBackgroundWhite));
        ThemeBind.updateAll();
    }

    protected void invalidateNewsGlass() {
        if (newsGlass != null) newsGlass.factory.invalidateAllLinkedViews();
        if (fragmentView != null) fragmentView.invalidate();
    }

    @Override public ArrayList<ThemeDescription> getThemeDescriptions() {
        ArrayList<ThemeDescription> descriptions = super.getThemeDescriptions();
        descriptions.add(new ThemeDescription(null, 0, null, null, null, this::onThemeColorsChanged, Theme.key_windowBackgroundWhite));
        descriptions.add(new ThemeDescription(null, 0, null, null, null, this::onThemeColorsChanged, Theme.key_windowBackgroundWhiteBlackText));
        return descriptions;
    }

    protected final class NewsGlass {
        private final BlurredBackgroundSourceColor color = new BlurredBackgroundSourceColor();
        private final BlurredBackgroundSourceRenderNode source;
        public final BlurredBackgroundDrawableViewFactory factory;
        private IBlur3Capture capture;
        private FrameLayout root;

        NewsGlass() {
            color.setColor(getThemedColor(Theme.key_windowBackgroundWhite));
            source = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? new BlurredBackgroundSourceRenderNode(color) : null;
            factory = new BlurredBackgroundDrawableViewFactory(source != null ? source : color);
            factory.setLinkedViewsRef(new me.vkryl.core.reference.ReferenceList<>());
            factory.setLiquidGlassEffectAllowed(LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS));
            if (source != null) {
                source.setupRenderer(new RenderNodeWithHash.Renderer() {
                    @Override public void renderNodeUpdateDisplayList(Canvas canvas) {
                        if (capture != null && root != null) capture.capture(canvas, new RectF(0, 0, root.getWidth(), root.getHeight()));
                    }
                });
                source.setBlur(12f);
                source.setUnderSource(color);
            }
        }

        public void setViews(FrameLayout root, ViewPagerFixed pager, View header, Theme.ResourcesProvider resources) {
            this.root = root;
            factory.setSourceRootView(new ViewPositionWatcher(root), root);
            if (header != null && header.getParent() != root) {
                org.telegram.messenger.AndroidUtilities.removeFromParent(header);
                root.addView(header, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, android.view.Gravity.TOP));
            }
            root.getViewTreeObserver().addOnPreDrawListener(() -> {
                if (source != null) source.setSize(root.getWidth(), root.getHeight());
                return true;
            });
        }

        public void setCapture(IBlur3Capture capture) { this.capture = capture; }
        public void observe(androidx.recyclerview.widget.RecyclerView list) {
            list.addOnScrollListener(new androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
                @Override public void onScrolled(androidx.recyclerview.widget.RecyclerView view, int dx, int dy) {
                    invalidateNewsGlass();
                }
            });
        }
        public void setClipView(View view) { if (root != null) root.setClipChildren(view != null); }
        public BlurredBackgroundSourceRenderNode getGlassSource() { return source; }
        public BlurredBackgroundSourceRenderNode getFrostedGlassSource() { return source; }
    }
}
