package ttk.muxiuesd.ui.components.chat;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.math.GridPoint2;
import game.muxiuesd.bedrockcore.app.ui.abs.UIComponent;
import game.muxiuesd.bedrockcore.app.ui.components.UIPanel;
import ttk.muxiuesd.command.CommandAssistant;
import ttk.muxiuesd.command.CommandParameter;
import ttk.muxiuesd.command.CommandSuggestion;
import ttk.muxiuesd.command.RegisteredCommand;
import ttk.muxiuesd.registry.Fonts;
import ttk.muxiuesd.util.Util;

import java.util.List;

/**
 * 聊天屏中的命令提示层：显示完整用法、当前参数说明和可输入候选。
 * <p>它只是 CommandAssistant 的只读展示，不属于聊天消息历史，也不接收输入。
 * 文本框保持焦点；上/下键由 ChatUIScreen 交给 CommandAssistant，Tab 确认后才写回文本框。</p>
 */
public final class ChatCommandHintsOverlay extends UIComponent {
    public static final int FONT_SIZE = 16;
    public static final float FONT_SCALE = 0.5f;
    public static final int MAX_VISIBLE_SUGGESTIONS = 6;

    private static final float PADDING_X = 4f;
    private static final float PADDING_Y = 3f;
    private static final float LINE_GAP = 1f;
    private static final float ROW_PADDING_Y = 1f;
    private static final float DESCRIPTION_GAP = 6f;
    private static final float INPUT_GAP = 4f;

    private static final Color PANEL_COLOR = new Color(0f, 0f, 0f, 0.68f);
    private static final Color SELECTED_ROW_COLOR = new Color(1f, 0.86f, 0.5f, 0.22f);
    private static final Color TITLE_COLOR = new Color(1f, 0.86f, 0.5f, 1f);
    private static final Color NORMAL_COLOR = Color.WHITE;
    private static final Color DESCRIPTION_COLOR = new Color(0.82f, 0.84f, 0.88f, 1f);
    private static final Color FILLED_PARAMETER_COLOR = new Color(0.68f, 0.9f, 0.68f, 1f);
    private static final Color ACTIVE_PARAMETER_COLOR = new Color(1f, 0.86f, 0.5f, 1f);
    private static final Color PENDING_PARAMETER_COLOR = new Color(0.72f, 0.72f, 0.72f, 1f);
    private static final Color WARNING_COLOR = new Color(1f, 0.55f, 0.45f, 1f);

    private final CommandAssistant assistant;
    private final GlyphLayout measureLayout = new GlyphLayout();

    public ChatCommandHintsOverlay (CommandAssistant assistant) {
        super(0f, 0f, 0f, 0f, new GridPoint2(1, 1));
        if (assistant == null) throw new IllegalArgumentException("assistant must not be null");
        this.assistant = assistant;
        this.setEnabled(false);
        this.setVisible(false);
        // 消息历史和输入框都使用默认层级；提示层后绘制，浮在历史记录之上。
        this.setZIndex(100);
    }

    /**
     * 根据输入框的位置和宽度摆放提示层。每次文本或光标变化后由聊天屏调用；
     * 隐藏时只同步可见性，不改变聊天历史、输入框焦点或文本。
     */
    public void updateLayout (float inputX, float inputWidth, float inputBottom, float inputHeight) {
        if (!this.assistant.isCommandContext() || inputWidth <= 0f) {
            this.setVisible(false);
            return;
        }

        BitmapFont font = Fonts.MC.getFont(FONT_SIZE);
        font.getData().setScale(FONT_SCALE);
        float lineHeight;
        try {
            lineHeight = font.getLineHeight();
        } finally {
            font.getData().setScale(1f);
        }

        int rows = this.getRowCount();
        float rowHeight = lineHeight + ROW_PADDING_Y * 2f;
        float height = PADDING_Y * 2f + rows * rowHeight + Math.max(0, rows - 1) * LINE_GAP;
        this.setSize(inputWidth, height);
        this.setPosition(inputX, inputBottom + inputHeight + INPUT_GAP);
        this.setVisible(true);
    }

    private int getRowCount () {
        List<CommandSuggestion> suggestions = this.assistant.getSuggestions();
        if (this.assistant.isRootContext()) {
            return 1 + (suggestions.isEmpty() ? 1 : this.getVisibleSuggestionCount());
        }
        if (this.assistant.isUnknownCommand()) return 1;

        // 完整用法和当前参数说明始终显示。
        int rows = 2;
        if (this.assistant.getCurrentParameter() != null) {
            rows += suggestions.isEmpty() ? 1 : 1 + this.getVisibleSuggestionCount();
        }
        return rows;
    }

    private int getVisibleSuggestionCount () {
        return Math.min(MAX_VISIBLE_SUGGESTIONS, this.assistant.getSuggestions().size());
    }

    /** 选中项始终位于可见窗口内；所有候选仍可用上/下键循环选择。 */
    private int getVisibleSuggestionStart () {
        int total = this.assistant.getSuggestions().size();
        int count = this.getVisibleSuggestionCount();
        if (count <= 0) return 0;
        int selected = Math.max(0, this.assistant.getSelectedIndex());
        int centered = selected - count / 2;
        return Math.max(0, Math.min(centered, total - count));
    }

    @Override
    public void draw (Batch batch, UIPanel parent) {
        if (!this.isVisible() || !this.assistant.isCommandContext()) return;

        BitmapFont font = Fonts.MC.getFont(FONT_SIZE);
        font.getData().setScale(FONT_SCALE);
        try {
            float x = this.getAbsX();
            float y = this.getAbsY();
            float width = this.getWidth();
            batch.setColor(PANEL_COLOR);
            batch.draw(Util.getWhitePixel(), x, y, width, this.getHeight());
            batch.setColor(Color.WHITE);

            float rowTop = y + this.getHeight() - PADDING_Y;
            float rowHeight = font.getLineHeight() + ROW_PADDING_Y * 2f;
            float rowStep = rowHeight + LINE_GAP;
            if (this.assistant.isRootContext()) {
                this.drawRootRows(batch, font, x, width, rowTop, rowHeight, rowStep);
            } else if (this.assistant.isUnknownCommand()) {
                this.drawLeftText(batch, font, x + PADDING_X, width - PADDING_X * 2f,
                    this.getBaseline(font, rowTop, rowHeight),
                    "未找到命令，请检查命令名；可输入 /help 查看可用命令", WARNING_COLOR);
            } else {
                this.drawCommandRows(batch, font, x, width, rowTop, rowHeight, rowStep);
            }
        } finally {
            font.getData().setScale(1f);
            font.setColor(Color.WHITE);
            batch.setColor(Color.WHITE);
        }
    }

    private void drawRootRows (Batch batch, BitmapFont font, float x, float width,
                               float rowTop, float rowHeight, float rowStep) {
        List<CommandSuggestion> suggestions = this.assistant.getSuggestions();
        String title = suggestions.isEmpty()
            ? "命令候选  ↑↓ 选择  Tab 确认  Enter 执行"
            : "命令候选 " + (this.assistant.getSelectedIndex() + 1) + "/" + suggestions.size() + "  ↑↓ 选择  Tab 确认  Enter 执行";
        this.drawLeftText(batch, font, x + PADDING_X, width - PADDING_X * 2f,
            this.getBaseline(font, rowTop, rowHeight), title, TITLE_COLOR);

        rowTop -= rowStep;
        if (suggestions.isEmpty()) {
            this.drawLeftText(batch, font, x + PADDING_X, width - PADDING_X * 2f,
                this.getBaseline(font, rowTop, rowHeight),
                "没有匹配的命令，可继续输入；Enter 会提交当前文本", DESCRIPTION_COLOR);
            return;
        }

        int start = this.getVisibleSuggestionStart();
        int count = this.getVisibleSuggestionCount();
        for (int i = start; i < start + count; i++) {
            this.drawCandidateRow(batch, font, x, width, rowTop, rowHeight, i, "/" + suggestions.get(i).value(), suggestions.get(i).description());
            rowTop -= rowStep;
        }
    }

    private void drawCommandRows (Batch batch, BitmapFont font, float x, float width,
                                  float rowTop, float rowHeight, float rowStep) {
        RegisteredCommand command = this.assistant.getRegisteredCommand();
        if (command == null) return;
        this.drawUsage(batch, font, x, width, rowTop, rowHeight, command);
        rowTop -= rowStep;

        if (this.assistant.isExcessArguments()) {
            this.drawLeftText(batch, font, x + PADDING_X, width - PADDING_X * 2f,
                this.getBaseline(font, rowTop, rowHeight),
                "参数过多：该命令只接受 " + command.getParameters().size() + " 个参数", WARNING_COLOR);
            return;
        }

        CommandParameter parameter = this.assistant.getCurrentParameter();
        if (parameter == null) {
            this.drawLeftText(batch, font, x + PADDING_X, width - PADDING_X * 2f,
                this.getBaseline(font, rowTop, rowHeight), "按 Enter 执行当前命令", DESCRIPTION_COLOR);
            return;
        }

        this.drawLeftText(batch, font, x + PADDING_X, width - PADDING_X * 2f,
            this.getBaseline(font, rowTop, rowHeight),
            "当前参数 " + parameter.getDisplayText() + "：" + parameter.getDescription(), DESCRIPTION_COLOR);
        rowTop -= rowStep;

        List<CommandSuggestion> suggestions = this.assistant.getSuggestions();
        if (suggestions.isEmpty()) {
            String message = parameter.hasSuggestionSource()
                ? "没有匹配的候选项，可继续输入或按 Enter 提交"
                : "此参数可直接输入，按 Enter 执行";
            this.drawLeftText(batch, font, x + PADDING_X, width - PADDING_X * 2f,
                this.getBaseline(font, rowTop, rowHeight), message, DESCRIPTION_COLOR);
            return;
        }

        String title = "候选 " + (this.assistant.getSelectedIndex() + 1) + "/" + suggestions.size()
            + "  ↑↓ 选择  Tab 确认";
        this.drawLeftText(batch, font, x + PADDING_X, width - PADDING_X * 2f,
            this.getBaseline(font, rowTop, rowHeight), title, TITLE_COLOR);
        rowTop -= rowStep;

        int start = this.getVisibleSuggestionStart();
        int count = this.getVisibleSuggestionCount();
        for (int i = start; i < start + count; i++) {
            this.drawCandidateRow(batch, font, x, width, rowTop, rowHeight, i, suggestions.get(i).value(), suggestions.get(i).description());
            rowTop -= rowStep;
        }
    }

    /**
     * 用同一条参数元数据绘制完整用法：已填写、当前和待填写参数使用不同颜色。
     * 括号由 CommandParameter.getDisplayText 直接给出，因此 <必填> / [可选] 始终一致。
     */
    private void drawUsage (Batch batch, BitmapFont font, float x, float width,
                            float rowTop, float rowHeight, RegisteredCommand command) {
        float baseline = this.getBaseline(font, rowTop, rowHeight);
        float cursorX = x + PADDING_X;
        cursorX += this.drawSegment(batch, font, "用法：", cursorX, baseline, TITLE_COLOR);
        List<CommandParameter> parameters = command.getParameters();
        for (int i = 0; i < parameters.size(); i++) {
            cursorX += this.drawSegment(batch, font, " ", cursorX, baseline, TITLE_COLOR);
            Color color;
            if (i == this.assistant.getArgumentIndex() && !this.assistant.isExcessArguments()) {
                color = ACTIVE_PARAMETER_COLOR;
            } else if (this.assistant.hasArgumentValue(i)) {
                color = FILLED_PARAMETER_COLOR;
            } else {
                color = PENDING_PARAMETER_COLOR;
            }
            cursorX += this.drawSegment(batch, font, parameters.get(i).getDisplayText(), cursorX, baseline, color);
        }
    }

    private float drawSegment (Batch batch, BitmapFont font, String text, float x, float baseline, Color color) {
        this.measureLayout.setText(font, text);
        float width = this.measureLayout.width;
        font.setColor(color);
        font.draw(batch, text, x, baseline);
        return width;
    }

    private void drawCandidateRow (Batch batch, BitmapFont font, float x, float width,
                                   float rowTop, float rowHeight, int index, String value, String description) {
        float baseline = this.getBaseline(font, rowTop, rowHeight);
        if (index == this.assistant.getSelectedIndex()) {
            batch.setColor(SELECTED_ROW_COLOR);
            batch.draw(Util.getWhitePixel(), x + PADDING_X - 1f, rowTop - rowHeight, width - PADDING_X * 2f + 2f, rowHeight);
            batch.setColor(Color.WHITE);
        }

        float textX = x + PADDING_X + 2f;
        float availableWidth = width - PADDING_X * 2f - 2f;
        String shownValue = this.fitText(font, value, availableWidth);
        this.measureLayout.setText(font, shownValue);
        float valueWidth = this.measureLayout.width;
        font.setColor(index == this.assistant.getSelectedIndex() ? TITLE_COLOR : NORMAL_COLOR);
        font.draw(batch, shownValue, textX, baseline);

        float descriptionX = textX + valueWidth + DESCRIPTION_GAP;
        float descriptionWidth = textX + availableWidth - descriptionX;
        if (descriptionWidth > 0f && description != null && !description.isEmpty()) {
            String shownDescription = this.fitText(font, description, descriptionWidth);
            font.setColor(DESCRIPTION_COLOR);
            font.draw(batch, shownDescription, descriptionX, baseline);
        }
    }

    private void drawLeftText (Batch batch, BitmapFont font, float x, float maxWidth,
                               float baseline, String text, Color color) {
        String shown = this.fitText(font, text, maxWidth);
        font.setColor(color);
        font.draw(batch, shown, x, baseline);
    }

    private float getBaseline (BitmapFont font, float rowTop, float rowHeight) {
        return rowTop - ROW_PADDING_Y - font.getAscent();
    }

    /** 提示文字过长时截断，避免越出提示层；不会改动任何命令或聊天文本。 */
    private String fitText (BitmapFont font, String text, float maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0f) return "";
        this.measureLayout.setText(font, text);
        if (this.measureLayout.width <= maxWidth) return text;

        String ellipsis = "...";
        this.measureLayout.setText(font, ellipsis);
        float available = maxWidth - this.measureLayout.width;
        if (available <= 0f) return "";
        int end = 0;
        while (end < text.length()) {
            int next = end + Character.charCount(text.codePointAt(end));
            this.measureLayout.setText(font, text.substring(0, next));
            if (this.measureLayout.width > available) break;
            end = next;
        }
        return text.substring(0, end) + ellipsis;
    }
}
