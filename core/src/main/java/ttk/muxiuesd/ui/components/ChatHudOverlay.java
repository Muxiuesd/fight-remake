package ttk.muxiuesd.ui.components;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.math.GridPoint2;
import com.badlogic.gdx.utils.Array;
import game.muxiuesd.bedrockcore.app.ui.components.UIPanel;
import ttk.muxiuesd.registry.Fonts;
import ttk.muxiuesd.system.ChatSystem;
import ttk.muxiuesd.ui.components.chat.ChatMessage;
import ttk.muxiuesd.util.Util;

import java.util.ArrayList;

/**
 * 世界聊天消息栏，用于HUD和聊天输入界面。
 * <p>只负责展示；消息记录和显示倒计时由 {@link ChatSystem} 持有，本组件不保存第二份消息。
 * 通过不同的组件实例展示相同记录，不显示消息时不会绘制任何内容。
 */
public class ChatHudOverlay extends UIPanel {
    private static final float MARGIN_X = 4f;
    private static final float BOTTOM_OFFSET = 34f;
    private static final float TOP_MARGIN = 4f;
    private static final float TEXT_PADDING_X = 2f;
    private static final float TEXT_PADDING_Y = 1f;
    private static final float ROW_SPACING = 1f;
    private static final float BACKGROUND_ALPHA = 0.35f;
    private static final int FONT_SIZE = 16;
    private static final float FONT_SCALE = 0.5f;

    private final ChatSystem chatSystem;
    private final ArrayList<ChatRow> rows = new ArrayList<>();
    private final GlyphLayout measureLayout = new GlyphLayout();
    private float viewportWidth;
    private float viewportHeight;
    private long cachedRevision = -1L;
    private float cachedViewportWidth = -1f;

    public ChatHudOverlay (ChatSystem chatSystem) {
        super(0f, 0f, 0f, 0f, new GridPoint2(1, 1));
        this.chatSystem = chatSystem;
        //纯展示组件，不参与鼠标命中，避免挡住游戏操作。
        this.setEnabled(false);
    }

    @Override
    public void resize (float width, float height) {
        super.resize(width, height);
        this.viewportWidth = width;
        this.viewportHeight = height;
    }

    @Override
    public void draw (Batch batch, UIPanel parent) {
        if (!this.chatSystem.isMessageBarVisible()) return;
        if (this.viewportWidth <= 0f || this.viewportHeight <= 0f) return;

        BitmapFont font = Fonts.MC.getFont(FONT_SIZE);
        font.getData().setScale(FONT_SCALE);
        try {
            this.refreshRows(font);
            if (this.rows.isEmpty()) return;

            float ascent = font.getAscent();
            float lineHeight = font.getLineHeight();
            float rowHeight = lineHeight + TEXT_PADDING_Y * 2f;
            float rowStep = rowHeight + ROW_SPACING;
            float stackLeft = -this.viewportWidth / 2f + MARGIN_X;
            float stackBottom = -this.viewportHeight / 2f + BOTTOM_OFFSET;
            float maxTop = this.viewportHeight / 2f - TOP_MARGIN;
            font.setColor(Color.WHITE);

            //从最新一行开始自底向上摆放，最新的消息离底边最近。
            int drawnRows = 0;
            for (int i = this.rows.size() - 1; i >= 0; i--) {
                float rowBottom = stackBottom + drawnRows * rowStep;
                if (rowBottom + rowHeight > maxTop) break;
                ChatRow row = this.rows.get(i);
                float backgroundWidth = row.width + TEXT_PADDING_X * 2f;
                batch.setColor(0f, 0f, 0f, BACKGROUND_ALPHA);
                batch.draw(Util.getWhitePixel(), stackLeft, rowBottom, backgroundWidth, rowHeight);
                batch.setColor(Color.WHITE);
                font.setColor(Color.WHITE);
                //直接用字体绘制，避免把玩家输入里的&&x误当成颜色控制标记。
                font.draw(batch, row.text, stackLeft + TEXT_PADDING_X,
                    rowBottom + rowHeight - TEXT_PADDING_Y - ascent);
                drawnRows++;
            }
        } finally {
            font.getData().setScale(1f);
            batch.setColor(Color.WHITE);
        }
    }

    /**
     * 在消息记录或GUI宽度改变后重新换行。换行产生的显示行不算额外的消息。
     */
    private void refreshRows (BitmapFont font) {
        long revision = this.chatSystem.getRevision();
        if (revision == this.cachedRevision && this.viewportWidth == this.cachedViewportWidth) return;
        this.cachedRevision = revision;
        this.cachedViewportWidth = this.viewportWidth;
        this.rows.clear();

        float maxTextWidth = this.viewportWidth - MARGIN_X * 2f - TEXT_PADDING_X * 2f;
        if (maxTextWidth <= 0f) return;
        Array<ChatMessage> messages = this.chatSystem.getMessages();
        for (int i = 0; i < messages.size; i++) {
            this.wrapText(messages.get(i).getDisplayText(), font, maxTextWidth);
        }
    }

    /**
     * 按字符换行并记录每行的显示宽度。
     */
    private void wrapText (String text, BitmapFont font, float maxTextWidth) {
        StringBuilder line = new StringBuilder();
        int index = 0;
        while (index < text.length()) {
            int codePoint = text.codePointAt(index);
            int charCount = Character.charCount(codePoint);
            if (codePoint == '\n' || codePoint == '\r') {
                this.addRow(line, font);
                line.setLength(0);
                index += charCount;
                continue;
            }

            int lengthBefore = line.length();
            line.appendCodePoint(codePoint);
            this.measureLayout.setText(font, line.toString());
            if (this.measureLayout.width > maxTextWidth && lengthBefore > 0) {
                //当前字符放不下：先输出之前已经放下的部分，再把这个字符留给下一行。
                line.setLength(lengthBefore);
                this.addRow(line, font);
                line.setLength(0);
                if (codePoint != ' ') line.appendCodePoint(codePoint);
            }
            index += charCount;
        }
        this.addRow(line, font);
    }

    private void addRow (StringBuilder line, BitmapFont font) {
        if (line.length() == 0) return;
        String text = line.toString();
        this.measureLayout.setText(font, text);
        this.rows.add(new ChatRow(text, this.measureLayout.width));
    }

    /**一条已经完成换行的可视文本行。*/
    private static final class ChatRow {
        private final String text;
        private final float width;

        private ChatRow (String text, float width) {
            this.text = text;
            this.width = width;
        }
    }
}
