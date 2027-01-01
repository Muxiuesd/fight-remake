package ttk.muxiuesd.util;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import game.muxiuesd.bedrockcore.font.FontHolder;

import java.util.Objects;

/**
 * 文本测量与绘制工具。
 * <p>字体持有者只保留一份固定栅格字体；调用方通过 {@link #useFont(FontHolder, float)}
 * 指定实际显示大小。作用域把 {@code font.getScaleX() == renderSize / rasterSize} 设置好，并在
 * 关闭时恢复进入前的缩放、字体颜色，避免共用字体时互相影响。作用域内读取的
 * {@link FontScope#getLineHeight()}、{@link FontScope#getAscent()} 等已经是实际显示大小的度量，
 * 不能再乘一次缩放。</p>
 * <p>{@link FontScope#baselineFromTop(float)} 是统一的“顶边 → 基线”换算：组件位置按
 * 左上角（y 向上坐标系中的行顶边）给出，字体绘制参数则使用基线。字面文本与彩色标记文本
 * 有不同的测量和绘制入口，不能混用。</p>
 * <p>测量结果只返回数值，共享的 {@link GlyphLayout} 不会提供给调用方缓存。</p>
 */
public final class TextUtil {
    private static final GlyphLayout MEASURE_LAYOUT = new GlyphLayout();

    private TextUtil () {
    }

    /** 打开一个指定实际显示大小的字体作用域。必须用 try-with-resources 关闭。 */
    public static FontScope useFont (FontHolder fontHolder, float renderSize) {
        return new FontScope(fontHolder, renderSize);
    }

    /** 去掉有效颜色标记后的文本渲染宽度。宽度在指定的实际显示大小下测量。 */
    public static float getTextRenderWidth (FontHolder fontHolder, float renderSize, String text) {
        try (FontScope font = useFont(fontHolder, renderSize)) {
            return font.measureColored(text);
        }
    }

    /** 字面文本的渲染宽度，不解析颜色标记。 */
    public static float getTextRenderWidthLiteral (FontHolder fontHolder, float renderSize, String text) {
        try (FontScope font = useFont(fontHolder, renderSize)) {
            return font.measureLiteral(text);
        }
    }

    /** 去掉有效颜色标记后的文本字形高度。 */
    public static float getTextRenderHeight (FontHolder fontHolder, float renderSize, String text) {
        try (FontScope font = useFont(fontHolder, renderSize)) {
            return font.measureColoredHeight(text);
        }
    }

    /** 字面文本的字形高度，不解析颜色标记。 */
    public static float getTextRenderHeightLiteral (FontHolder fontHolder, float renderSize, String text) {
        try (FontScope font = useFont(fontHolder, renderSize)) {
            return font.measureLiteralHeight(text);
        }
    }

    /**
     * 渲染带颜色标记的文本。
     * @param baseline 文本基线（不是组件左上角的顶边）
     */
    public static void draw (Batch batch, FontHolder fontHolder, float renderSize, String text,
                             float x, float baseline) {
        draw(batch, fontHolder, renderSize, text, x, baseline, Color.WHITE);
    }

    /** 渲染带颜色标记的文本（支持默认颜色）。{@code baseline} 是字体基线。 */
    public static void draw (Batch batch, FontHolder fontHolder, float renderSize, String text,
                             float x, float baseline, Color defaultColor) {
        try (FontScope font = useFont(fontHolder, renderSize)) {
            font.drawColored(batch, text, x, baseline, defaultColor);
        }
    }

    /** 按字面值渲染文本，不解析颜色标记；{@code baseline} 是字体基线。 */
    public static void drawLiteral (Batch batch, FontHolder fontHolder, float renderSize, String text,
                                    float x, float baseline) {
        drawLiteral(batch, fontHolder, renderSize, text, x, baseline, Color.WHITE);
    }

    public static void drawLiteral (Batch batch, FontHolder fontHolder, float renderSize, String text,
                                    float x, float baseline, Color color) {
        try (FontScope font = useFont(fontHolder, renderSize)) {
            font.drawLiteral(batch, text, x, baseline, color);
        }
    }

    /**
     * 一种字体在指定实际显示大小下的临时样式作用域。
     * 负责设置字体缩放，并在关闭时恢复进入前的缩放与 RGBA 数值。
     */
    public static final class FontScope implements AutoCloseable {
        private final BitmapFont font;
        private final float scale;
        private final float oldScaleX;
        private final float oldScaleY;
        private final float oldR;
        private final float oldG;
        private final float oldB;
        private final float oldA;
        private boolean closed;

        private FontScope (FontHolder fontHolder, float renderSize) {
            Objects.requireNonNull(fontHolder, "fontHolder");
            if (!Float.isFinite(renderSize) || renderSize <= 0f) {
                throw new IllegalArgumentException("renderSize must be finite and positive");
            }
            this.font = fontHolder.getFont();
            this.scale = renderSize / fontHolder.getRasterSize();
            this.oldScaleX = font.getScaleX();
            this.oldScaleY = font.getScaleY();
            Color oldColor = font.getColor();
            this.oldR = oldColor.r;
            this.oldG = oldColor.g;
            this.oldB = oldColor.b;
            this.oldA = oldColor.a;
            font.getData().setScale(this.scale);
            font.setColor(Color.WHITE);
        }

        private void ensureOpen () {
            if (this.closed) throw new IllegalStateException("FontScope is closed");
        }

        public BitmapFont getFont () {
            this.ensureOpen();
            return this.font;
        }

        /** 当前实际缩放倍率；不是实际显示像素大小。 */
        public float getScale () {
            this.ensureOpen();
            return this.scale;
        }

        /** 已按当前缩放计算的行高，可直接用于布局。 */
        public float getLineHeight () {
            this.ensureOpen();
            return this.font.getLineHeight();
        }

        /** 已按当前缩放计算的上伸高度。 */
        public float getAscent () {
            this.ensureOpen();
            return this.font.getAscent();
        }

        /** 已按当前缩放计算的下伸高度（通常为负）。 */
        public float getDescent () {
            this.ensureOpen();
            return this.font.getDescent();
        }

        /** 统一换算：给定文本行的顶边，返回字体绘制所需的基线。 */
        public float baselineFromTop (float topY) {
            return topY - this.getAscent();
        }

        /** 字面文本宽度；不解析颜色标记。 */
        public float measureLiteral (String text) {
            this.ensureOpen();
            MEASURE_LAYOUT.setText(this.font, text == null ? "" : text);
            return MEASURE_LAYOUT.width;
        }

        public float measureLiteralHeight (String text) {
            this.ensureOpen();
            MEASURE_LAYOUT.setText(this.font, text == null ? "" : text);
            return MEASURE_LAYOUT.height;
        }

        /** 带颜色标记文本的显示宽度（标记自身不占宽度）。 */
        public float measureColored (String text) {
            this.ensureOpen();
            MEASURE_LAYOUT.setText(this.font, getPlainText(text));
            return MEASURE_LAYOUT.width;
        }

        public float measureColoredHeight (String text) {
            this.ensureOpen();
            MEASURE_LAYOUT.setText(this.font, getPlainText(text));
            return MEASURE_LAYOUT.height;
        }

        /** 用白色作为默认颜色绘制带颜色标记的文本。 */
        public void drawColored (Batch batch, String text, float x, float baseline) {
            this.drawColored(batch, text, x, baseline, Color.WHITE);
        }

        public void drawColored (Batch batch, String text, float x, float baseline, Color defaultColor) {
            this.ensureOpen();
            if (text == null || text.isEmpty()) return;
            Color initialColor = defaultColor == null ? Color.WHITE : defaultColor;
            Color currentColor = initialColor;
            float oldR = this.font.getColor().r;
            float oldG = this.font.getColor().g;
            float oldB = this.font.getColor().b;
            float oldA = this.font.getColor().a;
            float oldPackedColor = batch.getPackedColor();
            float currentX = x;
            try {
                batch.setColor(Color.WHITE);
                int i = 0;
                int length = text.length();
                while (i < length) {
                    if (i + 2 < length && text.charAt(i) == '&' && text.charAt(i + 1) == '&') {
                        char colorChar = text.charAt(i + 2);
                        if (ttk.muxiuesd.ui.text.Text.COLOR_MAP.containsKey(colorChar)) {
                            currentColor = ttk.muxiuesd.ui.text.Text.COLOR_MAP.get(colorChar);
                            i += 3;
                            continue;
                        }
                    }
                    int start = i;
                    while (i < length) {
                        if (i + 2 < length && text.charAt(i) == '&' && text.charAt(i + 1) == '&') {
                            char colorChar = text.charAt(i + 2);
                            if (ttk.muxiuesd.ui.text.Text.COLOR_MAP.containsKey(colorChar)) break;
                        }
                        i++;
                    }
                    if (start < i) {
                        String segment = text.substring(start, i);
                        float segmentWidth = this.measureColored(segment);
                        this.font.setColor(currentColor);
                        this.font.draw(batch, segment, currentX, baseline);
                        currentX += segmentWidth;
                    }
                }
            } finally {
                this.font.setColor(oldR, oldG, oldB, oldA);
                batch.setPackedColor(oldPackedColor);
            }
        }

        public void drawLiteral (Batch batch, String text, float x, float baseline, Color color) {
            this.ensureOpen();
            if (text == null || text.isEmpty()) return;
            Color oldColor = this.font.getColor();
            float oldR = oldColor.r;
            float oldG = oldColor.g;
            float oldB = oldColor.b;
            float oldA = oldColor.a;
            float oldPackedColor = batch.getPackedColor();
            try {
                batch.setColor(Color.WHITE);
                this.font.setColor(color == null ? Color.WHITE : color);
                this.font.draw(batch, text, x, baseline);
            } finally {
                this.font.setColor(oldR, oldG, oldB, oldA);
                batch.setPackedColor(oldPackedColor);
            }
        }

        @Override
        public void close () {
            if (this.closed) return;
            this.closed = true;
            this.font.setColor(oldR, oldG, oldB, oldA);
            this.font.getData().setScale(oldScaleX, oldScaleY);
        }
    }

    /**
     * 获取去掉颜色标记的纯文本
     * @param text 包含颜色标记的文本，如 "&&g绿色文本&&b红色文本"
     * @return 去掉所有颜色标记后的纯文本，如 "绿色文本红色文本"
     */
    public static String getPlainText (String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }

        StringBuilder result = new StringBuilder();
        int length = text.length();
        int i = 0;

        while (i < length) {
            // 检查是否是颜色标记 "&&x"
            if (i + 2 < length &&
                text.charAt(i) == '&' &&
                text.charAt(i + 1) == '&') {

                char colorChar = text.charAt(i + 2);
                // 检查是否是有效的颜色字符（在colorMap中）
                if (ttk.muxiuesd.ui.text.Text.COLOR_MAP.containsKey(colorChar)) {
                    // 跳过颜色标记 "&&x"（3个字符）
                    i += 3;
                    continue;
                }
            }

            // 普通字符，添加到结果中
            result.append(text.charAt(i));
            i++;
        }

        return result.toString();
    }
}
