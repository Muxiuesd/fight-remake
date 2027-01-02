package ttk.muxiuesd.ui.text;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import game.muxiuesd.bedrockcore.app.ui.components.UIPanel;
import game.muxiuesd.bedrockcore.font.FontHolder;
import ttk.muxiuesd.registry.Fonts;
import ttk.muxiuesd.util.TextUtil;

/**
 * 可限制显示字符数和像素宽度的单行文本 UI。
 * <p>文本来源是 {@link Text}，每次解析都使用当前语言与动态参数，随后才做显示截断。
 * {@code &&x} 是零宽颜色标记：它不占可见字符位置，前缀保留已经生效的颜色；省略号是
 * 独立的白色 run，不继承截断前最后一个颜色。字符上限按可见 Unicode 码点计算（不拆代理对，
 * 不按字素簇），超过上限时最后一个显示位置留给省略号。像素宽度不足时同样以省略号收尾。
 * 只删掉至少一个可见码点时才加省略号，刚好达到上限不加；省略号本身放不下时不显示。</p>
 * <p>文本只有一行，换行、制表等控制字符显示为空格（CRLF 算一个空格），不会产生额外行。</p>
 * <p>绘制时 {@link #getX()}、{@link #getY()} 表示文本行的左上角；{@link #getRenderSize()}
 * 是实际显示的像素大小。截断、测宽和绘制使用同一份 {@link TextUtil.ColoredText} run 模型。</p>
 */
public class LimitedTextUI extends TextUI {
    public static final String ELLIPSIS = "…";

    private int maxCharacters = Integer.MAX_VALUE;
    private float maxWidth = Float.POSITIVE_INFINITY;

    public LimitedTextUI () {
        this(Text.literal(""));
    }

    public LimitedTextUI (String text) {
        this(Text.literal(text), Integer.MAX_VALUE);
    }

    public LimitedTextUI (String text, int maxCharacters) {
        this(Text.literal(text), maxCharacters);
    }

    public LimitedTextUI (Text text) {
        this(text, Integer.MAX_VALUE);
    }

    public LimitedTextUI (Text text, int maxCharacters) {
        this(Fonts.MC, text, DEFAULT_RENDER_SIZE, maxCharacters);
    }

    /**
     * @param maxCharacters 最多显示的可见 Unicode 码点数（包含省略号、不包含颜色标记）；0 表示不显示
     */
    public LimitedTextUI (FontHolder fontHolder, String text, float renderSize, int maxCharacters) {
        this(fontHolder, Text.literal(text), renderSize, maxCharacters);
    }

    public LimitedTextUI (FontHolder fontHolder, Text text, float renderSize, int maxCharacters) {
        super(fontHolder, text, renderSize);
        this.setMaxCharacters(maxCharacters);
    }

    /** 返回经过字符上限和宽度上限处理后的可见文本（不含颜色标记）。 */
    public String getDisplayText () {
        try (TextUtil.FontScope font = TextUtil.useFont(this.getFontHolder(), this.getRenderSize())) {
            return this.resolveDisplay(font).getPlainText();
        }
    }

    /** 返回当前实际显示文本的 run 宽度。 */
    @Override
    public float getRenderWidth () {
        try (TextUtil.FontScope font = TextUtil.useFont(this.getFontHolder(), this.getRenderSize())) {
            return this.resolveDisplay(font).measure(font);
        }
    }

    @Override
    public void draw (Batch batch, UIPanel parent) {
        try (TextUtil.FontScope font = TextUtil.useFont(this.getFontHolder(), this.getRenderSize())) {
            TextUtil.ColoredText display = this.resolveDisplay(font);
            if (display.isEmpty()) return;
            //getY() 是这一行文字的顶边；字体绘制参数 y 是基线，统一从顶边换算。
            font.drawColored(batch, display, this.getX(), font.baselineFromTop(this.getY()));
        }
    }

    /** 字符上限先于像素上限；width 截断仍使用带颜色的 run，不会把标记当字符或让省略号继承颜色。 */
    private TextUtil.ColoredText resolveDisplay (TextUtil.FontScope font) {
        String resolved = normalize(this.getText().getString());
        TextUtil.ColoredText source = TextUtil.parseColored(resolved, Color.WHITE);
        int visibleCount = source.getCodePointCount();
        if (visibleCount == 0 || this.maxCharacters == 0) return TextUtil.ColoredText.EMPTY;

        boolean characterTruncated = visibleCount > this.maxCharacters;
        int contentLimit = characterTruncated ? this.maxCharacters - 1 : visibleCount;
        TextUtil.ColoredText content = source.takeCodePoints(contentLimit);
        TextUtil.ColoredText characterLimited = characterTruncated
            ? content.withEllipsis(ELLIPSIS, Color.WHITE) : content;
        if (Float.isInfinite(this.maxWidth) || characterLimited.measure(font) <= this.maxWidth) {
            return characterLimited;
        }

        //宽度不足：先确认省略号本身放得下，再找能放下的最长内容前缀；省略号固定用白色。
        float ellipsisWidth = font.measureLiteral(ELLIPSIS);
        if (ellipsisWidth > this.maxWidth) return TextUtil.ColoredText.EMPTY;

        int bestCount = 0;
        for (int count = 1; count <= contentLimit; count++) {
            float candidateWidth = content.takeCodePoints(count).withEllipsis(ELLIPSIS, Color.WHITE).measure(font);
            if (candidateWidth <= this.maxWidth) bestCount = count;
        }
        return content.takeCodePoints(bestCount).withEllipsis(ELLIPSIS, Color.WHITE);
    }

    private static String normalize (String text) {
        if (text == null || text.isEmpty()) return "";
        StringBuilder result = null;
        int start = 0;
        for (int index = 0; index < text.length();) {
            int codePoint = text.codePointAt(index);
            int step = Character.charCount(codePoint);
            if (Character.isISOControl(codePoint)) {
                if (result == null) result = new StringBuilder(text.length());
                result.append(text, start, index).append(' ');
                //CRLF 是一组换行控制符，只显示成一个空格。
                if (codePoint == '\r' && index + step < text.length()
                    && text.codePointAt(index + step) == '\n') {
                    step += 1;
                }
                index += step;
                start = index;
            } else {
                index += step;
            }
        }
        if (result == null) return text;
        return result.append(text, start, text.length()).toString();
    }

    public int getMaxCharacters () {
        return this.maxCharacters;
    }

    /** @param maxCharacters 最多显示的可见码点数（包含省略号、不包含颜色标记），不能小于 0 */
    public LimitedTextUI setMaxCharacters (int maxCharacters) {
        if (maxCharacters < 0) {
            throw new IllegalArgumentException("maxCharacters must not be negative");
        }
        this.maxCharacters = maxCharacters;
        return this;
    }

    public float getMaxWidth () {
        return this.maxWidth;
    }

    /** @param maxWidth 可用像素宽度；非负数，{@link Float#POSITIVE_INFINITY} 表示不限制 */
    public LimitedTextUI setMaxWidth (float maxWidth) {
        if (Float.isNaN(maxWidth) || maxWidth < 0f) {
            throw new IllegalArgumentException("maxWidth must be non-negative");
        }
        this.maxWidth = maxWidth;
        return this;
    }

    @Override
    public LimitedTextUI setText (Text text) {
        super.setText(text);
        return this;
    }

    @Override
    public LimitedTextUI setText (String text) {
        super.setText(text);
        return this;
    }

    @Override
    public LimitedTextUI setFontHolder (FontHolder fontHolder) {
        super.setFontHolder(fontHolder);
        return this;
    }

    @Override
    public LimitedTextUI setRenderSize (float renderSize) {
        super.setRenderSize(renderSize);
        return this;
    }
}
