package ttk.muxiuesd.ui.components.chat;

import com.badlogic.gdx.graphics.g2d.BitmapFont;
import ttk.muxiuesd.registry.Fonts;

/**
 * 聊天消息栏与命令提示层共用的显示区域和行数预算。
 * <p>两者都位于输入框上方的同一块纵向区域，使用相同的字体大小、行高与行距。
 * 行数按折行后的实际显示行计算；{@link #MAX_VISIBLE_ROWS} 是共同的最大行数，
 * 较小的视口则只能使用能完整放入该区域的整行。
 */
public final class ChatDisplayLayout {
    /** 输入框上方窗口最多容纳的显示行数（含长消息折行和命令提示的全部行）。 */
    public static final int MAX_VISIBLE_ROWS = 16;
    /** 窗口底边到GUI视口底边的距离：输入框在更下方，留出间隔。 */
    public static final float BOTTOM_OFFSET = 34f;
    /** 窗口顶边到GUI视口顶边的距离。 */
    public static final float TOP_MARGIN = 4f;
    public static final int FONT_SIZE = ChatMessageWidget.FONT_SIZE;
    public static final float FONT_SCALE = ChatMessageWidget.FONT_SCALE;
    public static final float TEXT_PADDING_Y = ChatMessageWidget.TEXT_PADDING_Y;
    public static final float ROW_SPACING = ChatMessageWidget.ROW_SPACING;

    private ChatDisplayLayout () {
    }

    /** 输入框上方聊天显示窗口的底边（GUI视口坐标，原点在视口中心）。 */
    public static float getVisibleAreaBottom (float viewportHeight) {
        return -viewportHeight / 2f + BOTTOM_OFFSET;
    }

    /** 输入框上方聊天显示窗口的顶边（GUI视口坐标）。 */
    public static float getVisibleAreaTop (float viewportHeight) {
        return viewportHeight / 2f - TOP_MARGIN;
    }

    /** 输入框上方可供聊天消息或命令提示使用的实际高度。 */
    public static float getVisibleAreaHeight (float viewportHeight) {
        if (!(viewportHeight > 0f) || !Float.isFinite(viewportHeight)) return 0f;
        return Math.max(0f, getVisibleAreaTop(viewportHeight) - getVisibleAreaBottom(viewportHeight));
    }

    /** 一行包含文字上下内边距的实际绘制高度。 */
    public static float getRowHeight (float lineHeight) {
        return lineHeight + TEXT_PADDING_Y * 2f;
    }

    /** 相邻显示行顶边之间的距离：行高加行距。 */
    public static float getRowStep (float lineHeight) {
        return getRowHeight(lineHeight) + ROW_SPACING;
    }

    /**
     * 按视口高度与字体行高计算聊天窗口最多可显示的整行数。
     * <p>与实际绘制使用同一套行高、行距和上下边界，保证算出的行数能完整放下且不越界。
     */
    public static int getVisibleRowCapacity (float viewportHeight, float lineHeight) {
        if (!(viewportHeight > 0f) || !Float.isFinite(viewportHeight)
            || !(lineHeight > 0f) || !Float.isFinite(lineHeight)) return 0;
        float rowHeight = getRowHeight(lineHeight);
        float rowStep = getRowStep(lineHeight);
        float availableHeight = getVisibleAreaHeight(viewportHeight);
        if (availableHeight < rowHeight || rowStep <= 0f) return 0;
        int capacity = (int) Math.floor((availableHeight + ROW_SPACING) / rowStep);
        if (capacity <= 0) return 0;
        return Math.min(MAX_VISIBLE_ROWS, capacity);
    }

    /** 若干显示行按共用行高、行距堆叠后的实际像素高度；0行不占高度。 */
    public static float getVisibleRowsHeight (int rows, float lineHeight) {
        if (rows <= 0) return 0f;
        return rows * getRowHeight(lineHeight) + (rows - 1) * ROW_SPACING;
    }

    /** 聊天栏窗口能够显示到的最高实际高度，即共同的行预算上限。 */
    public static float getMaximumVisibleHeight (float viewportHeight, float lineHeight) {
        return getVisibleRowsHeight(getVisibleRowCapacity(viewportHeight, lineHeight), lineHeight);
    }

    /** 量取缩放后聊天字体的行高；使用后恢复字体原有缩放，供两个聊天显示组件共享。 */
    public static float measureLineHeight () {
        BitmapFont font = Fonts.MC.getFont(FONT_SIZE);
        font.getData().setScale(FONT_SCALE);
        try {
            return font.getLineHeight();
        } finally {
            font.getData().setScale(1f);
        }
    }
}
