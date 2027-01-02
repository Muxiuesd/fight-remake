package ttk.muxiuesd.ui.text;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector2;
import game.muxiuesd.bedrockcore.app.ui.abs.UIComponent;
import game.muxiuesd.bedrockcore.app.ui.components.UIPanel;
import game.muxiuesd.bedrockcore.font.FontHolder;
import ttk.muxiuesd.registry.Fonts;
import ttk.muxiuesd.util.TextUtil;

/**
 * 文本UI组件。
 * <p>{@link #getX()}、{@link #getY()} 是文本行的左上角。{@code renderSize} 是实际显示像素大小，
 * 不是字体栅格大小，也不是缩放倍率。组件持有 {@link Text}，每次绘制和测宽时才解析当前语言及
 * 动态参数；解析结果的 {@code &&x} 颜色标记交给 {@link TextUtil} 的共享 run 模型处理和绘制。</p>
 * */
public class TextUI extends UIComponent {
    public static final float DEFAULT_RENDER_SIZE = Fonts.MC_RENDER_SIZE;

    private Text text;
    private FontHolder fontHolder;
    private float renderSize;

    public TextUI () {
        this(Text.literal("Null"));
    }
    public TextUI (String text) {
        this(Text.literal(text));
    }
    public TextUI (FontHolder fontHolder, String text, float renderSize) {
        this(fontHolder, Text.literal(text), renderSize);
    }
    public TextUI (Text text) {
        this(Fonts.MC, text, DEFAULT_RENDER_SIZE);
    }
    public TextUI (FontHolder fontHolder, Text text, float renderSize) {
        this.text = text == null ? Text.literal("") : text;
        this.fontHolder = fontHolder;
        this.setRenderSize(renderSize);
    }

    @Override
    public void draw (Batch batch, UIPanel parent) {
        String resolved = this.getText().getString();
        try (TextUtil.FontScope font = TextUtil.useFont(this.getFontHolder(), this.getRenderSize())) {
            font.drawColored(batch, resolved, this.getX(),
                font.baselineFromTop(this.getY()), Color.WHITE);
        }
    }

    /**
     * 获取整个文本按当前实际显示大小渲染出来的宽度。
     * */
    public float getRenderWidth () {
        return TextUtil.getTextRenderWidth(this.getFontHolder(), this.getRenderSize(), this.getText().getString());
    }

    /** 组件持有的文本来源；绘制时解析，而不是在 setText 时固化。 */
    public Text getText () {
        return this.text;
    }

    public TextUI setText (Text text) {
        this.text = text == null ? Text.literal("") : text;
        return this;
    }

    /** 便捷重载：直接提供的字符串作为字面文本，不查语言包。 */
    public TextUI setText (String text) {
        return this.setText(Text.literal(text));
    }

    public FontHolder getFontHolder () {
        return this.fontHolder;
    }

    public TextUI setFontHolder (FontHolder fontHolder) {
        this.fontHolder = fontHolder;
        return this;
    }

    /** 实际显示的字体像素大小。 */
    public float getRenderSize () {
        return this.renderSize;
    }

    public TextUI setRenderSize (float renderSize) {
        if (!Float.isFinite(renderSize) || renderSize <= 0f) {
            throw new IllegalArgumentException("renderSize must be finite and positive");
        }
        this.renderSize = renderSize;
        return this;
    }

    @Override
    public TextUI setPosition (float x, float y) {
        super.setPosition(x, y);
        return this;
    }

    @Override
    public TextUI setPosition (Vector2 pos) {
        super.setPosition(pos);
        return this;
    }
}
