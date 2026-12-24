package ttk.muxiuesd.ui.components;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.GridPoint2;
import com.badlogic.gdx.utils.Array;
import game.muxiuesd.bedrockcore.app.ui.abs.UIComponent;
import game.muxiuesd.bedrockcore.app.ui.components.UIPanel;
import ttk.muxiuesd.registry.Fonts;
import ttk.muxiuesd.system.ChatSystem;
import ttk.muxiuesd.ui.components.chat.ChatMessage;
import ttk.muxiuesd.ui.components.chat.ChatMessageWidget;
import ttk.muxiuesd.util.Util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 世界聊天消息栏，用于HUD和聊天输入界面。
 * <p>只负责展示；消息记录和显示倒计时由 {@link ChatSystem} 持有，本组件不保存第二份消息。
 * 通过不同的组件实例展示相同记录，不显示消息时不会绘制任何内容。
 * <p>每条逻辑消息对应一个 {@link ChatMessageWidget}，它拥有完整的折行结果并负责绘制。
 * 本组件是消息组件的容器：负责窗口位置、按显示行滚动、把消息裁到窗口边界以及显示滚动条。
 * 窗口最多显示 {@link #MAX_VISIBLE_ROWS} 个排版后的显示行，不再是按消息条数限制；
 * 一条长消息可以独立占满窗口，窗口的上下边缘也可以截断一条消息。
 * HUD实例不开启历史浏览，始终显示最新16行且不显示滚动条；聊天输入界面可滚动查看更早的行。
 */
public class ChatHudOverlay extends UIPanel {
    /** 消息栏窗口中最多包含的排版显示行数，不是逻辑消息条数。 */
    public static final int MAX_VISIBLE_ROWS = 16;
    private static final float MARGIN_X = 4f;
    private static final float BOTTOM_OFFSET = 34f;
    private static final float TOP_MARGIN = 4f;
    private static final float TEXT_PADDING_X = ChatMessageWidget.TEXT_PADDING_X;
    private static final float TEXT_PADDING_Y = ChatMessageWidget.TEXT_PADDING_Y;
    private static final float ROW_SPACING = ChatMessageWidget.ROW_SPACING;
    private static final int FONT_SIZE = ChatMessageWidget.FONT_SIZE;
    private static final float FONT_SCALE = ChatMessageWidget.FONT_SCALE;
    /// 每行消息连同文字左右内边距，最多占 GUI 视口宽度的三分之二
    private static final float MESSAGE_MAX_WIDTH_RATIO = 2f / 3f;

    /// 滚动条可见部分和鼠标命中区域分开，细滑块仍容易用鼠标按住。
    private static final float SCROLLBAR_WIDTH = 3f;
    private static final float SCROLLBAR_HIT_WIDTH = 9f;
    /// 左侧滚动条列和消息文字之间的空隙。
    private static final float SCROLLBAR_TEXT_GAP = 2f;
    private static final float SCROLLBAR_MIN_THUMB_HEIGHT = 12f;
    /// 比消息背景的0.35更深，保证半透明滑块在不显示轨道时也清晰可辨。
    private static final float SCROLLBAR_ALPHA = 0.65f;

    private final ChatSystem chatSystem;
    /// 只有聊天输入界面的实例开启历史浏览，HUD中的实例始终显示最新消息。
    private final boolean historyNavigationEnabled;
    /// 与 ChatSystem 当前消息列表同序的每消息组件。组件引用在刷新之间保留，交互状态不会散失。
    private final ArrayList<ChatMessageWidget> messageWidgets = new ArrayList<>();
    private final HashMap<Long, ChatMessageWidget> messageWidgetsById = new HashMap<>();
    private float viewportWidth;
    private float viewportHeight;
    private long cachedRevision = -1L;
    private int cachedMessageCount = -1;
    private float cachedViewportWidth = -1f;
    private float cachedViewportHeight = -1f;

    /// 每条消息的第一条排版行在全部排版行中的下标，刷新折行时一起重建。
    private int[] messageStartRows = new int[0];
    /// 所有消息折行后的全部显示行数。
    private int rowCount;
    /// 当前视口按字体行高能容纳的显示行数，同时受 MAX_VISIBLE_ROWS 限制。
    private int visibleRowCapacity;
    private float rowStep;
    /// 当前屏幕最上方显示的显示行下标。滚动到底时等于最大可滚动位置。
    private int topRowIndex;
    /// 处在最新消息的底部时跟随新消息；翻到历史中时保留当前查看位置。
    private boolean followLatest = true;

    public ChatHudOverlay (ChatSystem chatSystem) {
        this(chatSystem, false);
    }

    public ChatHudOverlay (ChatSystem chatSystem, boolean historyNavigationEnabled) {
        super(0f, 0f, 0f, 0f, new GridPoint2(1, 1));
        this.chatSystem = chatSystem;
        this.historyNavigationEnabled = historyNavigationEnabled;
        //纯展示组件不处理鼠标；聊天界面的滚动条另由 ChatScrollBar 负责鼠标交互。
        this.setEnabled(false);
    }

    @Override
    public void resize (float width, float height) {
        super.resize(width, height);
        this.viewportWidth = width;
        this.viewportHeight = height;
        //overlay本身不直接参与顶层鼠标命中，这里只是为了给消息子组件一个与视口对齐的坐标系。
        this.setPosition(-width / 2f, -height / 2f);
        this.setSize(width, height);
    }

    /**
     * 回到最新消息所在位置。打开聊天界面时调用，重新进入总是从最新消息开始查看。
     */
    public void resetScroll () {
        this.refreshLayout();
        this.followLatest = true;
        this.topRowIndex = this.getLatestTopRowIndex();
        this.updateVisibleMessageWindow();
    }

    /**
     * 获取当前屏幕离最新消息底部向外跳过的渲染行数，0表示在最新位置。
     */
    public int getScrollOffset () {
        this.refreshLayout();
        return this.getLatestTopRowIndex() - this.topRowIndex;
    }

    /**
     * 获取最大可滚动距离，单位是换行后的渲染行数。
     */
    public int getMaxScrollOffset () {
        this.refreshLayout();
        return this.getLatestTopRowIndex();
    }

    /**
     * 向更早的消息滚动若干渲染行。实际位置会被限制在可滚动范围内。
     */
    public void scrollOlder (int rowCount) {
        if (!this.historyNavigationEnabled || rowCount <= 0) return;
        this.refreshLayout();
        int maxTop = this.getLatestTopRowIndex();
        if (maxTop <= 0) return;
        if (this.followLatest) this.topRowIndex = maxTop;
        this.followLatest = false;
        this.topRowIndex = Math.max(0, this.topRowIndex - rowCount);
        if (this.topRowIndex >= maxTop) {
            this.topRowIndex = maxTop;
            this.followLatest = true;
        }
        this.updateVisibleMessageWindow();
    }

    /**
     * 向更新的消息滚动若干渲染行。实际位置会被限制在可滚动范围内。
     */
    public void scrollNewer (int rowCount) {
        if (!this.historyNavigationEnabled || rowCount <= 0 || this.followLatest) return;
        this.refreshLayout();
        int maxTop = this.getLatestTopRowIndex();
        this.topRowIndex = Math.min(maxTop, this.topRowIndex + rowCount);
        if (this.topRowIndex >= maxTop) this.followLatest = true;
        this.updateVisibleMessageWindow();
    }

    /**
     * 把聊天界面的滚轮转换为历史记录的滚动。
     * <p>当前libGDX/LWJGL3实现中，滚轮向上时回调的amountY为负值，表示查看更早消息；
     * 向下为正值，表示查看更新消息。每个滚动单位滚动一行换行后的显示行，
     * 因此折行很多的一条消息也可以逐行看到完整内容。
     *
     * @param amountY 滚轮的纵向滚动量
     */
    public void scrollByWheel (float amountY) {
        if (!this.historyNavigationEnabled || amountY == 0f) return;
        int steps = Math.max(1, (int) Math.ceil(Math.abs(amountY)));
        if (amountY < 0f) {
            this.scrollOlder(steps);
        } else {
            this.scrollNewer(steps);
        }
    }

    /**
     * 当前是否应显示滚动条：只在聊天输入界面、历史内容超过可显示范围且轨道有可用高度时显示。
     */
    public boolean isScrollBarVisible () {
        this.refreshLayout();
        return this.historyNavigationEnabled
            && this.chatSystem.isMessageBarVisible()
            && this.getLatestTopRowIndex() > 0
            && this.getScrollBarTrackHeight() > 0f;
    }

    /** 滚动条可见部分的左边缘，位于消息栏最左侧。 */
    public float getScrollBarX () {
        return -this.viewportWidth / 2f + MARGIN_X;
    }

    /** 鼠标命中区域的左边缘，比3宽的滑块左右各多出3，便于拖动。 */
    public float getScrollBarHitX () {
        return this.getScrollBarX() - (SCROLLBAR_HIT_WIDTH - SCROLLBAR_WIDTH) / 2f;
    }

    public float getScrollBarHitWidth () {
        return SCROLLBAR_HIT_WIDTH;
    }

    /** 滚动轨道底边与最新消息的底边对齐。 */
    public float getScrollBarTrackBottom () {
        return -this.viewportHeight / 2f + BOTTOM_OFFSET;
    }

    public float getScrollBarTrackHeight () {
        return Math.max(0f, this.viewportHeight / 2f - TOP_MARGIN - this.getScrollBarTrackBottom());
    }

    /**
     * 滑块高度由可显示的行数占全部换行后内容的比例决定：消息越多、折行越多，滑块越短。
     * <p>比例使用总渲染行数减去最大滚动偏移，也就是视口实际能展示的等价行数。
     * 滑块高度与可拖动距离使用同一套范围，因此有滚动余量时滑块不会占满轨道拖不动。
     */
    public float getScrollBarThumbHeight () {
        this.refreshLayout();
        int rowCount = this.rowCount;
        float trackHeight = this.getScrollBarTrackHeight();
        if (rowCount <= 0 || trackHeight <= 0f) return 0f;
        int visibleEquivalentRows = rowCount - this.getLatestTopRowIndex();
        if (visibleEquivalentRows <= 0) return 0f;
        float ratio = (float) visibleEquivalentRows / (float) rowCount;
        return Math.min(trackHeight, Math.max(SCROLLBAR_MIN_THUMB_HEIGHT, trackHeight * ratio));
    }

    /**
     * 滑块底边在轨道上的位置。底部对应最新消息，顶部对应最旧的消息窗口。
     */
    public float getScrollBarThumbBottom () {
        int maxOffset = this.getMaxScrollOffset();
        int scrollOffset = maxOffset - this.topRowIndex;
        float usableHeight = this.getScrollBarTrackHeight() - this.getScrollBarThumbHeight();
        float progress = maxOffset <= 0 ? 0f : (float) scrollOffset / (float) maxOffset;
        return this.getScrollBarTrackBottom() + usableHeight * progress;
    }

    /**
     * 根据滑块底边位置反算并设置滚动位置，鼠标拖动时由滚动条组件调用。
     */
    public void scrollToThumbBottom (float thumbBottom) {
        if (!this.historyNavigationEnabled) return;
        this.refreshLayout();
        float usableHeight = this.getScrollBarTrackHeight() - this.getScrollBarThumbHeight();
        if (usableHeight <= 0f) return;
        float progress = (thumbBottom - this.getScrollBarTrackBottom()) / usableHeight;
        progress = Math.max(0f, Math.min(1f, progress));
        int maxTop = this.getLatestTopRowIndex();
        this.topRowIndex = maxTop - Math.round(progress * maxTop);
        this.followLatest = this.topRowIndex >= maxTop;
        this.updateVisibleMessageWindow();
    }

    @Override
    public void draw (Batch batch, UIPanel parent) {
        if (!this.chatSystem.isMessageBarVisible()) return;
        if (this.viewportWidth <= 0f || this.viewportHeight <= 0f) return;

        this.refreshLayout();
        this.updateVisibleMessageWindow();
        if (this.messageWidgets.isEmpty() || this.visibleRowCapacity <= 0) return;

        //子消息组件各自负责折行后的背景与文字；这里只负责让可见组件按窗口位置绘制。
        super.draw(batch, parent);

        if (this.isScrollBarVisible()) {
            batch.setColor(0f, 0f, 0f, SCROLLBAR_ALPHA);
            batch.draw(Util.getWhitePixel(), this.getScrollBarX(),
                this.getScrollBarThumbBottom(), SCROLLBAR_WIDTH, this.getScrollBarThumbHeight());
            batch.setColor(Color.WHITE);
        }
    }

    /**
     * 在消息记录、GUI宽度或高度改变后重新测量。换行产生的显示行不算额外的消息。
     * <p>组件按稳定消息身份复用；旧消息被裁掉时不会让同一条现存消息反复换一个新组件。
     * 宽度改变导致重新折行时，把窗口顶部锚定在原来那条消息及其行偏移上；
     * 已经跟随最新消息时则继续让窗口底边贴着最新行。
     */
    private void refreshLayout () {
        int messageCount = this.chatSystem.getMessages().size;
        long revision = this.chatSystem.getRevision();
        if (revision == this.cachedRevision && messageCount == this.cachedMessageCount
            && this.viewportWidth == this.cachedViewportWidth
            && this.viewportHeight == this.cachedViewportHeight) return;
        if (this.viewportWidth <= 0f || this.viewportHeight <= 0f) return;

        //先按旧布局记录窗口顶部的消息身份和消息内偏移，再同步并重新折行。
        long anchorMessageId = -1L;
        int anchorLineOffset = 0;
        int previousTopRow = this.topRowIndex;
        if (!this.followLatest) {
            int start = 0;
            for (int i = 0; i < this.messageWidgets.size(); i++) {
                ChatMessageWidget widget = this.messageWidgets.get(i);
                int end = start + widget.getLineCount();
                if (this.topRowIndex >= start && this.topRowIndex < end) {
                    anchorMessageId = widget.getMessageId();
                    anchorLineOffset = this.topRowIndex - start;
                    break;
                }
                start = end;
            }
        }

        this.cachedRevision = revision;
        this.cachedMessageCount = messageCount;
        this.cachedViewportWidth = this.viewportWidth;
        this.cachedViewportHeight = this.viewportHeight;
        this.recalculateMetrics();
        float maxTextWidth = this.calculateMaxTextWidth();

        Array<ChatMessage> messages = this.chatSystem.getMessages();
        Set<Long> liveIds = new HashSet<>();
        for (int i = 0; i < messages.size; i++) liveIds.add(messages.get(i).getId());

        Iterator<Map.Entry<Long, ChatMessageWidget>> iterator =
            this.messageWidgetsById.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Long, ChatMessageWidget> entry = iterator.next();
            if (liveIds.contains(entry.getKey())) continue;
            ChatMessageWidget removed = entry.getValue();
            removed.clearVisibleRows();
            this.removeComponent(removed);
            iterator.remove();
        }

        ArrayList<ChatMessageWidget> orderedWidgets = new ArrayList<>(messageCount);
        int[] newStartRows = new int[messageCount];
        int totalRows = 0;
        int resolvedAnchorTop = -1;
        for (int i = 0; i < messageCount; i++) {
            ChatMessage message = messages.get(i);
            ChatMessageWidget widget = this.messageWidgetsById.get(message.getId());
            if (widget == null) {
                widget = new ChatMessageWidget(message);
                this.messageWidgetsById.put(message.getId(), widget);
                this.addComponent(widget);
            }
            widget.layout(maxTextWidth);
            newStartRows[i] = totalRows;
            int lineCount = widget.getLineCount();
            if (message.getId() == anchorMessageId && lineCount > 0) {
                resolvedAnchorTop = totalRows + Math.min(anchorLineOffset, lineCount - 1);
            }
            totalRows += lineCount;
            orderedWidgets.add(widget);
        }

        this.messageStartRows = newStartRows;
        this.rowCount = totalRows;
        this.messageWidgets.clear();
        this.messageWidgets.addAll(orderedWidgets);
        if (!this.hasSameComponentOrder(orderedWidgets)) {
            this.getComponents().clear();
            this.getComponents().addAll(orderedWidgets);
        }

        int maxTop = this.getLatestTopRowIndex();
        if (this.followLatest) {
            this.topRowIndex = maxTop;
        } else {
            int targetTop = previousTopRow;
            if (resolvedAnchorTop >= 0) {
                targetTop = resolvedAnchorTop;
            } else if (anchorMessageId != -1L) {
                //原来窗口顶部的那条消息已经被裁掉，转向当前最旧的消息窗口。
                targetTop = 0;
            }
            this.topRowIndex = Math.max(0, Math.min(maxTop, targetTop));
            if (this.topRowIndex >= maxTop) this.followLatest = true;
        }
        this.updateVisibleMessageWindow();
    }

    private boolean hasSameComponentOrder (ArrayList<ChatMessageWidget> orderedWidgets) {
        if (this.getComponents().size() != orderedWidgets.size()) return false;
        int index = 0;
        for (UIComponent component : this.getComponents()) {
            if (component != orderedWidgets.get(index)) return false;
            index++;
        }
        return true;
    }

    /** 以缩放后的字体重新计算行高和最多可显示的行数。 */
    private void recalculateMetrics () {
        BitmapFont font = Fonts.MC.getFont(FONT_SIZE);
        font.getData().setScale(FONT_SCALE);
        try {
            float rowHeight = font.getLineHeight() + TEXT_PADDING_Y * 2f;
            this.rowStep = rowHeight + ROW_SPACING;
            float availableHeight = this.viewportHeight / 2f - TOP_MARGIN
                - (-this.viewportHeight / 2f + BOTTOM_OFFSET);
            int capacity;
            if (availableHeight < rowHeight || this.rowStep <= 0f) {
                capacity = 0;
            } else {
                capacity = Math.max(0, (int) Math.floor((availableHeight + ROW_SPACING) / this.rowStep));
            }
            this.visibleRowCapacity = Math.min(MAX_VISIBLE_ROWS, capacity);
        } finally {
            font.getData().setScale(1f);
        }
    }

    private float calculateMaxTextWidth () {
        float maxMessageWidth = this.viewportWidth - MARGIN_X * 2f;
        if (this.historyNavigationEnabled) {
            maxMessageWidth -= SCROLLBAR_HIT_WIDTH + SCROLLBAR_TEXT_GAP;
        }
        maxMessageWidth = Math.min(maxMessageWidth, this.viewportWidth * MESSAGE_MAX_WIDTH_RATIO);
        return maxMessageWidth - TEXT_PADDING_X * 2f;
    }

    /**
     * 最新视图中的最上方行：只受最多16个显示行和真实可用高度的限制，不再受消息条数限制。
     */
    private int getLatestTopRowIndex () {
        if (this.rowCount <= 0 || this.visibleRowCapacity <= 0) return 0;
        return Math.max(0, this.rowCount - this.visibleRowCapacity);
    }

    /**
     * 把当前窗口可见的连续行交给消息组件，并设置组件相对 overlay 的位置。
     * 只有与窗口有交集的消息组件才可见；窗口边界会直接截断消息组件自己的可见行窗口。
     */
    private void updateVisibleMessageWindow () {
        if (this.messageWidgets.isEmpty() || this.visibleRowCapacity <= 0
            || this.topRowIndex < 0 || this.topRowIndex >= this.rowCount) {
            this.hideAllMessageWidgets();
            return;
        }
        int windowEnd = Math.min(this.rowCount, this.topRowIndex + this.visibleRowCapacity);
        if (windowEnd <= this.topRowIndex) {
            this.hideAllMessageWidgets();
            return;
        }

        //overlay左上角在(-vw/2,-vh/2)，所以相对坐标里的边距与旧绘制坐标一一对应。
        float stackLocalX = MARGIN_X;
        if (this.historyNavigationEnabled) {
            stackLocalX += SCROLLBAR_HIT_WIDTH + SCROLLBAR_TEXT_GAP;
        }
        for (int i = 0; i < this.messageWidgets.size(); i++) {
            ChatMessageWidget widget = this.messageWidgets.get(i);
            int start = this.messageStartRows[i];
            int end = start + widget.getLineCount();
            int visibleStart = Math.max(start, this.topRowIndex);
            int visibleEnd = Math.min(end, windowEnd);
            if (visibleStart < visibleEnd) {
                widget.showRows(visibleStart - start, visibleEnd - visibleStart);
                float localBottom = BOTTOM_OFFSET + (windowEnd - visibleEnd) * this.rowStep;
                widget.setPosition(stackLocalX, localBottom);
            } else {
                widget.clearVisibleRows();
            }
        }
    }

    private void hideAllMessageWidgets () {
        for (int i = 0; i < this.messageWidgets.size(); i++) {
            this.messageWidgets.get(i).clearVisibleRows();
        }
    }

    /** 当前窗口最多可显示的显示行数；实际不会超过 MAX_VISIBLE_ROWS。 */
    public int getVisibleRowCapacity () {
        this.refreshLayout();
        return this.visibleRowCapacity;
    }

    /** 全部保存消息折行后的显示行总数。 */
    public int getTotalRowCount () {
        this.refreshLayout();
        return this.rowCount;
    }

    public int getTopRowIndex () {
        this.refreshLayout();
        return this.topRowIndex;
    }

    public boolean isFollowingLatest () {
        this.refreshLayout();
        return this.followLatest;
    }

    /** 与当前消息列表同序的只读组件视图，供表现层或测试核对每个消息的窗口状态。 */
    public List<ChatMessageWidget> getMessageWidgets () {
        this.refreshLayout();
        return Collections.unmodifiableList(this.messageWidgets);
    }
}
