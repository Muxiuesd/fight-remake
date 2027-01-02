package ttk.muxiuesd.ui.components.chat;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.GridPoint2;
import game.muxiuesd.bedrockcore.app.ui.abs.UIComponent;
import game.muxiuesd.bedrockcore.app.ui.components.UIPanel;
import ttk.muxiuesd.registry.Fonts;
import ttk.muxiuesd.util.TextUtil;
import ttk.muxiuesd.util.Util;

import java.util.ArrayList;

/**
 * 一条逻辑聊天消息对应的UI组件。
 * <p>一个组件拥有完整的一条消息，而不是一个排版行一个组件。组件自己测量并保存折行结果；
 * 当消息栏只露出其中一部分时，只绘制并暴露本次可见的连续行窗口。位置、窗口滚动和消息同步由
 * {@link ttk.muxiuesd.ui.components.ChatHudOverlay} 负责，组件本身不读取 ChatSystem，也不发送消息。</p>
 */
public class ChatMessageWidget extends UIComponent {
    public static final float FONT_RENDER_SIZE = Fonts.MC_RENDER_SIZE;
    public static final float TEXT_PADDING_X = 2f;
    public static final float TEXT_PADDING_Y = 1f;
    public static final float ROW_SPACING = 1f;
    public static final float BACKGROUND_ALPHA = 0.35f;
    private static final Color SYSTEM_TEXT_COLOR = new Color(1f, 0.86f, 0.5f, 1f);
    private static final Color ERROR_TEXT_COLOR = new Color(1f, 0.35f, 0.35f, 1f);

    private final ChatMessage message;
    private final long messageId;
    private final ArrayList<TextLine> lines = new ArrayList<>();

    private float ascent;
    private float rowHeight;
    private float rowStep;
    private String lastText;
    private float lastMaxTextWidth = Float.NaN;
    private int firstVisibleRow;
    private int visibleRowCount;

    public ChatMessageWidget (ChatMessage message) {
        super(0f, 0f, 0f, 0f, new GridPoint2(1, 1));
        if (message == null) throw new IllegalArgumentException("message must not be null");
        this.message = message;
        this.messageId = message.getId();
        this.setVisible(false);
    }

    /**
     * 按给定的最大文字宽度重新测量这条消息。宽度和文本不变时保留原有折行结果。
     * 高度变化只影响布局，不需要重新换行。
     */
    public void layout (float maxTextWidth) {
        String text = this.message.getDisplayText();
        if (text.equals(this.lastText) && Float.compare(maxTextWidth, this.lastMaxTextWidth) == 0) {
            return;
        }

        try (TextUtil.FontScope fontScope = TextUtil.useFont(Fonts.MC, FONT_RENDER_SIZE)) {
            //字体度量已随实际显示大小更新，不能再乘缩放倍率。
            float lineHeight = fontScope.getLineHeight();
            this.ascent = fontScope.getAscent();
            this.rowHeight = lineHeight + TEXT_PADDING_Y * 2f;
            this.rowStep = this.rowHeight + ROW_SPACING;
            this.lines.clear();
            if (maxTextWidth > 0f) {
                TextUtil.ColoredText colored = TextUtil.parseColored(text, this.getDefaultTextColor());
                this.wrapText(colored, fontScope, maxTextWidth);
            }
        }

        this.lastText = text;
        this.lastMaxTextWidth = maxTextWidth;
        this.clearVisibleRows();
    }

    /**
     * 显示这条消息中从 firstRow 开始的一段连续排版行。
     * 窗口可以落在消息中间，也可以在消息末尾之前结束；组件仍然只有一个。
     */
    public void showRows (int firstRow, int rowCount) {
        int lineCount = this.lines.size();
        int start = Math.max(0, Math.min(firstRow, lineCount));
        int end = Math.max(start, Math.min(lineCount, firstRow + rowCount));
        if (end <= start) {
            this.clearVisibleRows();
            return;
        }

        this.firstVisibleRow = start;
        this.visibleRowCount = end - start;
        float visibleWidth = 0f;
        for (int i = start; i < end; i++) {
            visibleWidth = Math.max(visibleWidth, this.lines.get(i).width);
        }
        this.setSize(visibleWidth + TEXT_PADDING_X * 2f,
            this.visibleRowCount * this.rowStep - ROW_SPACING);
        this.setVisible(true);
    }

    /** 隐藏这条消息，并清空本次可见窗口的记录。 */
    public void clearVisibleRows () {
        this.firstVisibleRow = 0;
        this.visibleRowCount = 0;
        this.setVisible(false);
    }

    @Override
    public void draw (Batch batch, UIPanel parent) {
        if (this.visibleRowCount <= 0 || this.lines.isEmpty()) return;

        float oldPackedColor = batch.getPackedColor();
        try (TextUtil.FontScope fontScope = TextUtil.useFont(Fonts.MC, FONT_RENDER_SIZE)) {
            float x = this.getAbsX();
            float y = this.getAbsY();
            //从可见窗口最下面一行向上画；行下标越大越靠下。
            for (int i = this.firstVisibleRow; i < this.firstVisibleRow + this.visibleRowCount; i++) {
                int distanceFromBottom = this.firstVisibleRow + this.visibleRowCount - 1 - i;
                float rowBottom = y + distanceFromBottom * this.rowStep;
                TextLine line = this.lines.get(i);
                batch.setColor(0f, 0f, 0f, BACKGROUND_ALPHA);
                batch.draw(Util.getWhitePixel(), x, rowBottom,
                    line.width + TEXT_PADDING_X * 2f, this.rowHeight);
                //按已经解析好的 run 绘制；类型默认色只是解析时的默认颜色，标记仍可覆盖它。
                fontScope.drawColored(batch, line.colored, x + TEXT_PADDING_X,
                    fontScope.baselineFromTop(rowBottom + this.rowHeight - TEXT_PADDING_Y));
            }
        } finally {
            batch.setPackedColor(oldPackedColor);
        }
    }

    private Color getDefaultTextColor () {
        return switch (this.message.getType()) {
            case SYSTEM -> SYSTEM_TEXT_COLOR;
            case ERROR -> ERROR_TEXT_COLOR;
            default -> Color.WHITE;
        };
    }

    /**
     * 按字符换行并记录每行的显示宽度，使每行文字连同背景不超过消息栏的最大宽度。
     * 换行产生的显示行仍属于同一个消息组件。
     */
    private void wrapText (TextUtil.ColoredText source, TextUtil.FontScope fontScope, float maxTextWidth) {
        TextUtil.ColoredText line = TextUtil.ColoredText.EMPTY;
        for (TextUtil.TextRun run : source.getRuns()) {
            String runText = run.getText();
            int index = 0;
            while (index < runText.length()) {
                int codePoint = runText.codePointAt(index);
                int charCount = Character.charCount(codePoint);
                String glyph = runText.substring(index, index + charCount);
                index += charCount;
                if (codePoint == '\n' || codePoint == '\r') {
                    this.addLine(line, fontScope);
                    line = TextUtil.ColoredText.EMPTY;
                    continue;
                }

                TextUtil.ColoredText candidate = line.appendRun(glyph, run.getColor());
                if (candidate.measure(fontScope) > maxTextWidth && !line.isEmpty()) {
                    //当前字符放不下：先输出之前已经放下的部分，再把这个字符留给下一行。
                    this.addLine(line, fontScope);
                    line = codePoint == ' ' ? TextUtil.ColoredText.EMPTY
                        : TextUtil.ColoredText.EMPTY.appendRun(glyph, run.getColor());
                } else {
                    line = candidate;
                }
            }
        }
        this.addLine(line, fontScope);
    }

    private void addLine (TextUtil.ColoredText line, TextUtil.FontScope fontScope) {
        if (line.isEmpty()) return;
        this.lines.add(new TextLine(line, line.measure(fontScope)));
    }

    public ChatMessage getMessage () {
        return this.message;
    }

    public long getMessageId () {
        return this.messageId;
    }

    /** 这条消息完整折行后的行数，不受当前可见窗口影响。 */
    public int getLineCount () {
        return this.lines.size();
    }

    public String getLineText (int index) {
        return this.lines.get(index).colored.getPlainText();
    }

    /** 一条已经解析并完成可见字符折行的彩色文本，不包含颜色标记。 */
    public TextUtil.ColoredText getLineColoredText (int index) {
        return this.lines.get(index).colored;
    }

    public float getLineWidth (int index) {
        return this.lines.get(index).width;
    }

    /** 当前可见窗口在这条消息中的首行下标。 */
    public int getFirstVisibleRow () {
        return this.firstVisibleRow;
    }

    /** 当前可见窗口包含的连续排版行数。 */
    public int getVisibleRowCount () {
        return this.visibleRowCount;
    }

    public float getRowHeight () {
        return this.rowHeight;
    }

    public float getRowStep () {
        return this.rowStep;
    }

    /** 一条已经完成换行的可视文本行，仅属于所在的消息组件。 */
    private static final class TextLine {
        private final TextUtil.ColoredText colored;
        private final float width;

        private TextLine (TextUtil.ColoredText colored, float width) {
            this.colored = colored;
            this.width = width;
        }
    }
}
