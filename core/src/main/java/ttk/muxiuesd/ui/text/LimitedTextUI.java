package ttk.muxiuesd.ui.text;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import game.muxiuesd.bedrockcore.app.ui.components.UIPanel;
import game.muxiuesd.bedrockcore.font.FontHolder;
import ttk.muxiuesd.registry.Fonts;

/**
 * 可限制显示字符数和像素宽度的单行文本 UI。
 * <p>
 * 文本按字面值绘制，不解析颜色标记。字符上限按 Unicode 码点计算；超过上限时，
 * 最后一个显示位置留给省略号。像素宽度不足时同样以省略号收尾，二者都在最终
 * 文本上生效。省略号本身放不下时不绘制，而不是越出可用宽度。文本只有一行，
 * 换行、制表等控制字符显示为空格（CRLF 算一个空格），不会产生额外行。</p>
 * <p>
 * 绘制时 {@link #getX()}、{@link #getY()} 表示文本行的左上角，字体缩放由本组件
 * 管理，并在绘制后恢复共享字体的缩放和颜色。</p>
 */
public class LimitedTextUI extends TextUI {
    public static final String ELLIPSIS = "…";

    private int maxCharacters = Integer.MAX_VALUE;
    private float maxWidth = Float.POSITIVE_INFINITY;
    private float fontScale = 1f;
    private String displayText = "";

    public LimitedTextUI () {
        this("");
    }

    public LimitedTextUI (String text) {
        this(text, Integer.MAX_VALUE);
    }

    public LimitedTextUI (String text, int maxCharacters) {
        this(Fonts.MC, text, FontHolder.FONT_SIZE, maxCharacters);
    }

    /**
     * @param maxCharacters 最多显示的 Unicode 码点数，包含省略号；0 表示不显示
     */
    public LimitedTextUI (FontHolder fontHolder, String text, int fontSize, int maxCharacters) {
        super(fontHolder, normalize(text), fontSize);
        this.setMaxCharacters(maxCharacters);
        this.setFontScale(FontHolder.FONT_SCALE);
    }

    /** 返回经过字符上限和宽度上限处理后的实际显示文本。 */
    public String getDisplayText () {
        return updateDisplayText();
    }

    /** 返回当前实际显示文本的字形宽度。 */
    @Override
    public float getRenderWidth () {
        this.updateDisplayText();
        return this.getGlyphLayout().width;
    }

    @Override
    public void draw (Batch batch, UIPanel parent) {
        String visibleText = this.updateDisplayText();
        if (visibleText.isEmpty()) return;

        BitmapFont font = this.getFontHolder().getFont(this.getFontSize());
        float oldScaleX = font.getScaleX();
        float oldScaleY = font.getScaleY();
        float oldR = font.getColor().r;
        float oldG = font.getColor().g;
        float oldB = font.getColor().b;
        float oldA = font.getColor().a;
        float oldBatchColor = batch.getPackedColor();
        try {
            font.getData().setScale(this.fontScale);
            font.setColor(Color.WHITE);
            batch.setColor(Color.WHITE);
            //getY() 是这一行文字的顶边；字体绘制参数 y 是基线，按行高和字体度量换算到基线。
            font.draw(batch, visibleText, this.getX(), this.getY() + font.getLineHeight() - font.getAscent());
        } finally {
            batch.setPackedColor(oldBatchColor);
            font.setColor(oldR, oldG, oldB, oldA);
            font.getData().setScale(oldScaleX, oldScaleY);
        }
    }

    private String updateDisplayText () {
        BitmapFont font = this.getFontHolder().getFont(this.getFontSize());
        float oldScaleX = font.getScaleX();
        float oldScaleY = font.getScaleY();
        font.getData().setScale(this.fontScale);
        try {
            String text = normalize(this.getText());
            int codePointCount = text.codePointCount(0, text.length());
            if (codePointCount == 0 || this.maxCharacters == 0) {
                this.displayText = "";
                this.getGlyphLayout().setText(font, this.displayText);
                return this.displayText;
            }

            //字符上限先于宽度上限执行。宽度仍需收尾时，内容前缀最多再留 maxCharacters - 1 位。
            int prefixEnd = text.length();
            if (codePointCount >= this.maxCharacters) {
                prefixEnd = codePointEnd(text, this.maxCharacters - 1);
            }
            String prefixSource = text.substring(0, prefixEnd);
            String characterLimited = codePointCount > this.maxCharacters
                ? prefixSource + ELLIPSIS
                : text;

            this.getGlyphLayout().setText(font, characterLimited);
            if (Float.isInfinite(this.maxWidth) || this.getGlyphLayout().width <= this.maxWidth) {
                this.displayText = characterLimited;
                return this.displayText;
            }

            //宽度不足：先确认省略号本身放得下，再找能放下的最长前缀。
            this.getGlyphLayout().setText(font, ELLIPSIS);
            if (this.getGlyphLayout().width > this.maxWidth) {
                this.displayText = "";
                this.getGlyphLayout().setText(font, this.displayText);
                return this.displayText;
            }
            String best = ELLIPSIS;
            StringBuilder prefixWithEllipsis = new StringBuilder(prefixSource.length() + ELLIPSIS.length());
            int index = 0;
            while (index < prefixSource.length()) {
                int codePoint = prefixSource.codePointAt(index);
                index += Character.charCount(codePoint);
                prefixWithEllipsis.appendCodePoint(codePoint);
                int prefixLength = prefixWithEllipsis.length();
                prefixWithEllipsis.append(ELLIPSIS);
                this.getGlyphLayout().setText(font, prefixWithEllipsis);
                if (this.getGlyphLayout().width <= this.maxWidth) {
                    best = prefixWithEllipsis.toString();
                } else {
                    break;
                }
                prefixWithEllipsis.setLength(prefixLength);
            }
            this.displayText = best;
            this.getGlyphLayout().setText(font, best);
            return this.displayText;
        } finally {
            font.getData().setScale(oldScaleX, oldScaleY);
        }
    }

    private static int codePointEnd (String text, int codePointCount) {
        int index = 0;
        for (int i = 0; i < codePointCount && index < text.length(); i++) {
            index += Character.charCount(text.codePointAt(index));
        }
        return index;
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

    /** @param maxCharacters 最多显示的码点数（包含省略号），不能小于 0 */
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

    public float getFontScale () {
        return this.fontScale;
    }

    public LimitedTextUI setFontScale (float fontScale) {
        if (!Float.isFinite(fontScale) || fontScale <= 0f) {
            throw new IllegalArgumentException("fontScale must be finite and positive");
        }
        this.fontScale = fontScale;
        return this;
    }

    @Override
    public LimitedTextUI setText (String text) {
        super.setText(normalize(text));
        return this;
    }

    @Override
    public LimitedTextUI setFontHolder (FontHolder fontHolder) {
        super.setFontHolder(fontHolder);
        return this;
    }

    @Override
    public LimitedTextUI setFontSize (int fontSize) {
        super.setFontSize(fontSize);
        return this;
    }
}

