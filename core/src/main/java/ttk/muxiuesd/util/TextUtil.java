package ttk.muxiuesd.util;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import game.muxiuesd.bedrockcore.font.FontHolder;
import ttk.muxiuesd.ui.text.Text;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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

    /**
     * 一段实际绘制的文本及其颜色。颜色标记不产生 run，也不占字符位置。
     * 每个 run 单独绘制与测宽，所以跨颜色边界的字形间距不会与测量结果不一致。
     */
    public static final class TextRun {
        private final String text;
        private final Color color;

        private TextRun (String text, Color color) {
            this.text = text;
            this.color = color == null ? Color.WHITE : color;
        }

        public String getText () {
            return this.text;
        }

        public Color getColor () {
            return this.color;
        }
    }

    /**
     * 带颜色文本的共享解析结果：渲染层只消费 run，不会再自行扫描颜色标记。
     * 可见字符按 Unicode 码点计数，代理对不可拆开；颜色标记是零宽 token。
     */
    public static final class ColoredText {
        public static final ColoredText EMPTY = new ColoredText(Collections.emptyList());

        private final List<TextRun> runs;
        private final String plainText;
        private final int codePointCount;

        private ColoredText (List<TextRun> runs) {
            this.runs = runs.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(runs));
            StringBuilder plain = new StringBuilder();
            for (TextRun run : this.runs) plain.append(run.text);
            this.plainText = plain.toString();
            this.codePointCount = this.plainText.codePointCount(0, this.plainText.length());
        }

        /** 当前的所有可见文本 run，按绘制顺序排列。 */
        public List<TextRun> getRuns () {
            return this.runs;
        }

        /** 去掉颜色标记后的可见文本。 */
        public String getPlainText () {
            return this.plainText;
        }

        public int getCodePointCount () {
            return this.codePointCount;
        }

        public boolean isEmpty () {
            return this.codePointCount == 0;
        }

        /** 与逐 run 绘制同样的分段方式测量总宽度。 */
        public float measure (FontScope font) {
            float width = 0f;
            for (TextRun run : this.runs) width += font.measureLiteral(run.text);
            return width;
        }

        /** 逐 run 的字形高度取最大值；空文本的高度为 0。 */
        public float measureHeight (FontScope font) {
            float height = 0f;
            for (TextRun run : this.runs) {
                MEASURE_LAYOUT.setText(font.getFont(), run.text);
                height = Math.max(height, MEASURE_LAYOUT.height);
            }
            return height;
        }

        /** 逐 run 绘制；调用方负责设置字号作用域、将 batch 颜色置白并在 finally 恢复共享状态。 */
        public void draw (FontScope font, Batch batch, float x, float baseline) {
            float currentX = x;
            for (TextRun run : this.runs) {
                font.getFont().setColor(run.color);
                font.getFont().draw(batch, run.text, currentX, baseline);
                currentX += font.measureLiteral(run.text);
            }
        }

        /** 只保留最前面的 count 个可见 Unicode 码点及其已经生效的颜色。 */
        public ColoredText takeCodePoints (int count) {
            if (count <= 0 || this.isEmpty()) return EMPTY;
            if (count >= this.codePointCount) return this;
            List<TextRun> result = new ArrayList<>();
            int remaining = count;
            for (TextRun run : this.runs) {
                if (remaining <= 0) break;
                String text = run.text;
                int end = 0;
                int taken = 0;
                while (end < text.length() && taken < remaining) {
                    end += Character.charCount(text.codePointAt(end));
                    taken++;
                }
                if (end > 0) result.add(new TextRun(text.substring(0, end), run.color));
                remaining -= taken;
            }
            return result.isEmpty() ? EMPTY : new ColoredText(result);
        }

        /** 追加一个独立的省略号 run；它不继承最后一个颜色标记后的颜色。 */
        public ColoredText withEllipsis (String ellipsis, Color color) {
            if (ellipsis == null || ellipsis.isEmpty()) return this;
            List<TextRun> result = new ArrayList<>(this.runs);
            result.add(new TextRun(ellipsis, color == null ? Color.WHITE : color));
            return new ColoredText(result);
        }

        /** 在末尾追加一段独立着色的文本；调用方自行保证这段文本不含需要再次解析的颜色标记。 */
        public ColoredText appendRun (String text, Color color) {
            if (text == null || text.isEmpty()) return this;
            Color resolvedColor = color == null ? Color.WHITE : color;
            List<TextRun> result = new ArrayList<>(this.runs);
            //聊天折行逐码点追加；同色时合并 run，避免一行文字拆成大量单字绘制。
            if (!result.isEmpty()) {
                int lastIndex = result.size() - 1;
                TextRun last = result.get(lastIndex);
                if (last.getColor().equals(resolvedColor)) {
                    result.set(lastIndex, new TextRun(last.getText() + text, resolvedColor));
                    return new ColoredText(result);
                }
            }
            result.add(new TextRun(text, resolvedColor));
            return new ColoredText(result);
        }
    }

    /**
     * 把原始文本解析为带颜色的 run。合法的 {@code &&x} 是零宽颜色标记，非法标记按字面字符保留。
     */
    public static ColoredText parseColored (String text, Color defaultColor) {
        if (text == null || text.isEmpty()) return ColoredText.EMPTY;
        Color currentColor = defaultColor == null ? Color.WHITE : defaultColor;
        List<TextRun> runs = new ArrayList<>();
        StringBuilder runText = new StringBuilder();
        int i = 0;
        while (i < text.length()) {
            if (i + 2 < text.length() && text.charAt(i) == '&' && text.charAt(i + 1) == '&') {
                char colorChar = text.charAt(i + 2);
                Color marked = Text.COLOR_MAP.get(colorChar);
                if (marked != null) {
                    if (!runText.isEmpty()) {
                        runs.add(new TextRun(runText.toString(), currentColor));
                        runText.setLength(0);
                    }
                    currentColor = marked;
                    i += 3;
                    continue;
                }
            }
            runText.append(text.charAt(i));
            i++;
        }
        if (!runText.isEmpty()) runs.add(new TextRun(runText.toString(), currentColor));
        return runs.isEmpty() ? ColoredText.EMPTY : new ColoredText(runs);
    }

    public static ColoredText parseColored (String text) {
        return parseColored(text, Color.WHITE);
    }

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
            return parseColored(text, Color.WHITE).measure(this);
        }

        public float measureColoredHeight (String text) {
            this.ensureOpen();
            return parseColored(text, Color.WHITE).measureHeight(this);
        }

        /** 用白色作为默认颜色绘制带颜色标记的文本。 */
        public void drawColored (Batch batch, String text, float x, float baseline) {
            this.drawColored(batch, text, x, baseline, Color.WHITE);
        }

        public void drawColored (Batch batch, String text, float x, float baseline, Color defaultColor) {
            this.ensureOpen();
            if (text == null || text.isEmpty()) return;
            ColoredText colored = parseColored(text, defaultColor == null ? Color.WHITE : defaultColor);
            this.drawColored(batch, colored, x, baseline);
        }

        /** 直接绘制已解析、可能已被截断的 run 模型，不再做第二遍颜色标记解析。 */
        public void drawColored (Batch batch, ColoredText colored, float x, float baseline) {
            this.ensureOpen();
            if (colored == null) return;
            if (colored.isEmpty()) return;
            float oldR = this.font.getColor().r;
            float oldG = this.font.getColor().g;
            float oldB = this.font.getColor().b;
            float oldA = this.font.getColor().a;
            float oldPackedColor = batch.getPackedColor();
            try {
                batch.setColor(Color.WHITE);
                colored.draw(this, batch, x, baseline);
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
        return parseColored(text, Color.WHITE).getPlainText();
    }
}
