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
 * 不是字体栅格大小，也不是缩放倍率。文本按带颜色标记的文本绘制和测量。</p>
 * */
public class TextUI extends UIComponent {
    public static final float DEFAULT_RENDER_SIZE = Fonts.MC_RENDER_SIZE;

    private String text;
    private FontHolder fontHolder;
    private float renderSize;

    public TextUI () {
        this("Null");
    }
    public TextUI (String text) {
        this(Fonts.MC, text, DEFAULT_RENDER_SIZE);
    }
    public TextUI (FontHolder fontHolder, String text, float renderSize) {
        this.text = text;
        this.fontHolder = fontHolder;
        this.setRenderSize(renderSize);
    }

    @Override
    public void draw (Batch batch, UIPanel parent) {
        try (TextUtil.FontScope font = TextUtil.useFont(this.getFontHolder(), this.getRenderSize())) {
            font.drawColored(batch, this.getText(), this.getX(),
                font.baselineFromTop(this.getY()), Color.WHITE);
        }
    }

    /**
     * 获取整个文本按当前实际显示大小渲染出来的宽度。
     * */
    public float getRenderWidth () {
        return TextUtil.getTextRenderWidth(this.getFontHolder(), this.getRenderSize(), this.getText());
    }

    public String getText () {
        return this.text;
    }

    public TextUI setText (String text) {
        this.text = text;
        return this;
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
