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
    public static final int FONT_SIZE = ChatDisplayLayout.FONT_SIZE;
    public static final float FONT_SCALE = ChatDisplayLayout.FONT_SCALE;

    private static final float PADDING_X = 4f;
    private static final float PADDING_Y = 3f;
    private static final float LINE_GAP = ChatDisplayLayout.ROW_SPACING;
    private static final float ROW_PADDING_Y = ChatDisplayLayout.TEXT_PADDING_Y;
    private static final float DESCRIPTION_GAP = 6f;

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
    private int totalRows;
    private int visibleSuggestionCount;
    private int maximumRowBudget;
    private float rowHeight;
    private float rowStep;

    public ChatCommandHintsOverlay (CommandAssistant assistant) {
        super(0f, 0f, 0f, 0f, new GridPoint2(1, 1));
        if (assistant == null) throw new IllegalArgumentException("assistant must not be null");
        this.assistant = assistant;
        this.setEnabled(false);
        // 消息历史和输入框都使用默认层级；提示层后绘制，浮在历史记录之上。
        this.setZIndex(100);
    }

    /**
     * 根据输入框的位置、宽度和视口高度布置提示层，并计算整个提示需要占用几行。
     * <p>提示层的全部行（用法、参数说明、候选标题和候选）都共用聊天栏的行高、行距和
     * 最高高度预算；预算内可显示的候选数量由剩余行数决定，不再固定为某个条数。
     * 这里只更新状态和尺寸，不切换 {@code visible}：是否属于聊天屏的组件集合由
     * {@code ChatUIScreen} 按本方法返回值决定。</p>
     *
     * @return 提示在共同的行预算内能完整放下时为 true；普通聊天或放不下时为 false
     */
    public boolean updateLayout (float inputX, float inputWidth, float viewportHeight) {
        this.totalRows = 0;
        this.visibleSuggestionCount = 0;
        this.maximumRowBudget = 0;
        if (!this.assistant.isCommandContext() || inputWidth <= 0f) return false;

        float lineHeight = ChatDisplayLayout.measureLineHeight();
        this.rowHeight = ChatDisplayLayout.getRowHeight(lineHeight);
        this.rowStep = ChatDisplayLayout.getRowStep(lineHeight);
        float budgetHeight = ChatDisplayLayout.getMaximumVisibleHeight(viewportHeight, lineHeight);
        int maxRows = (int) Math.floor((budgetHeight - PADDING_Y * 2f + LINE_GAP) / this.rowStep);
        while (maxRows > 0 && this.getPanelHeight(maxRows) > budgetHeight) maxRows--;
        this.maximumRowBudget = Math.max(0, maxRows);
        if (this.maximumRowBudget == 0) return false;

        List<CommandSuggestion> suggestions = this.assistant.getSuggestions();
        boolean hasCandidateList = this.hasCandidateList(suggestions);
        int fixedRows = this.getFixedRowCount(suggestions, hasCandidateList);
        // 有候选时至少要能显示当前选中项所在的一行，否则整个提示不挂载。
        if (fixedRows + (hasCandidateList ? 1 : 0) > this.maximumRowBudget) return false;
        if (hasCandidateList) {
            this.visibleSuggestionCount = Math.min(suggestions.size(), this.maximumRowBudget - fixedRows);
        }
        this.totalRows = fixedRows + this.visibleSuggestionCount;
        this.setSize(inputWidth, this.getPanelHeight(this.totalRows));
        this.setPosition(inputX, ChatDisplayLayout.getVisibleAreaBottom(viewportHeight));
        return true;
    }

    private float getPanelHeight (int rows) {
        return PADDING_Y * 2f + rows * this.rowHeight + Math.max(0, rows - 1) * LINE_GAP;
    }

    private boolean hasCandidateList (List<CommandSuggestion> suggestions) {
        if (suggestions.isEmpty()) return false;
        if (this.assistant.isRootContext()) return true;
        return !this.assistant.isUnknownCommand() && !this.assistant.isExcessArguments()
            && this.assistant.getCurrentParameter() != null;
    }

    /** 固定说明行数，不包含可滚动的候选行；候选区还须给选中项留至少一行。 */
    private int getFixedRowCount (List<CommandSuggestion> suggestions, boolean hasCandidateList) {
        if (this.assistant.isRootContext()) return hasCandidateList ? 1 : 2;
        if (this.assistant.isUnknownCommand()) return 1;
        // 普通命令：完整用法 + 当前状态/说明。有当前参数时还要一行参数说明或候选标题。
        if (this.assistant.isExcessArguments() || this.assistant.getCurrentParameter() == null) return 2;
        return 3;
    }

    public int getVisibleSuggestionCount () {
        return this.visibleSuggestionCount;
    }

    public int getTotalRowCount () {
        return this.totalRows;
    }

    public int getMaximumRowBudget () {
        return this.maximumRowBudget;
    }

    /** 选中项始终位于可见窗口内；所有候选仍可用上/下键循环选择。 */
    public int getVisibleSuggestionStart () {
        int total = this.assistant.getSuggestions().size();
        int count = this.getVisibleSuggestionCount();
        if (count <= 0) return 0;
        int selected = Math.max(0, this.assistant.getSelectedIndex());
        int centered = selected - count / 2;
        return Math.max(0, Math.min(centered, total - count));
    }

    @Override
    public void draw (Batch batch, UIPanel parent) {
        if (!this.assistant.isCommandContext() || this.totalRows <= 0) return;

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
            float rowHeight = this.rowHeight;
            float rowStep = this.rowStep;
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
