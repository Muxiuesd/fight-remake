package ttk.muxiuesd.ui.components;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.NinePatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import game.muxiuesd.bedrockcore.app.ui.abs.UIComponent;
import game.muxiuesd.bedrockcore.app.ui.components.UIPanel;
import game.muxiuesd.bedrockcore.font.FontHolder;
import game.muxiuesd.bedrockcore.util.TextureUtil;
import ttk.muxiuesd.Fight;
import ttk.muxiuesd.registry.Fonts;
import ttk.muxiuesd.ui.text.Text;
import ttk.muxiuesd.util.TextUtil;
import ttk.muxiuesd.util.Util;
import ttk.muxiuesd.world.entity.abs.StatusEffect;

/**
 * 单独一个状态效果的UI组件
 * <p>
 * 可以重复利用
 * */
public class EffectUI extends UIComponent {
    public static final float FONT_RENDER_SIZE = Fonts.MC_RENDER_SIZE; //字体实际显示大小

    /// 上下左右边界大小
    public static final int LEFT = 3;
    public static final int RIGHT = 3;
    public static final int TOP = 3;
    public static final int BOTTOM = 3;

    public static final float ICON_WIDTH = 18f;
    public static final float ICON_HEIGHT = 18f;

    private NinePatch background;
    private FontHolder fontHolder;
    private StatusEffect statusEffect;
    private StatusEffect.Data statusEffectData;
    private Text effectText;
    private Text effectDurationText = Text.ofText(Fight.ID("effect_duration"));
    // 每次 update 解析一次；同帧的尺寸测量与绘制使用同一份快照。
    private String displayEffectText = "";
    private String displayDurationText = "";


    public EffectUI () {
        this(
            TextureUtil.createNinePatch(
                Util.loadTextureRegion(
                    Fight.ID("effect_background"),
                    Fight.UITexturePath("effect_background.png")
                ),
                LEFT, RIGHT, TOP, BOTTOM
            ),
            Fonts.MC
        );
    }
    public EffectUI (NinePatch background, FontHolder fontHolder) {
        this.background = background;
        this.fontHolder = fontHolder;
    }

    @Override
    public void update (float delta) {
        //更新状态的持续时间文本以及状态等级
        this.getEffectDurationText().set(0, (int)this.getEffectData().getDuration());
        this.getEffectText().set(0, this.getEffectData().getLevel());
        this.displayEffectText = this.effectText == null ? "" : this.effectText.getString();
        this.displayDurationText = this.effectDurationText.getString();

        //计算背景的总宽度和高度
        int renderWidth = this.background.getTexture().getWidth() + LEFT + RIGHT;
        int renderHeight = this.background.getTexture().getHeight();

        if (this.effectText != null) {
            float effectTextWidth = TextUtil.getTextRenderWidth(
                this.getFontHolder(), FONT_RENDER_SIZE, this.displayEffectText);
            float effectDurationTextWidth = TextUtil.getTextRenderWidth(
                this.getFontHolder(), FONT_RENDER_SIZE, this.displayDurationText);

            renderWidth += (int) Math.max(effectTextWidth, effectDurationTextWidth);
        }

        setSize(renderWidth, renderHeight);
    }

    @Override
    public void draw (Batch batch, UIPanel parent) {
        float renderX = getAbsX();
        float renderY = getAbsY();
        /*if (parent != null) {
            //默认渲染在面板的右上角
            renderX += parent.getWidth();
            renderY += parent.getHeight();
        }*/
        StatusEffect effect = this.getStatusEffect();

        //绘制背景
        this.background.draw(batch, renderX, renderY, getWidth(), getHeight());

        TextureRegion uiTexture = effect.getIcon();

        float iconRenderX = renderX + LEFT;
        float iconRenderY = renderY + BOTTOM;

        //绘制状态效果的图标
        batch.draw(uiTexture, iconRenderX, iconRenderY, 18f, 18f);

        float textRenderX = iconRenderX + 2;
        float textRenderY = iconRenderY + 2;

        try (TextUtil.FontScope font = TextUtil.useFont(this.getFontHolder(), FONT_RENDER_SIZE)) {
            //绘制状态效果名称
            font.drawColored(batch, this.displayEffectText,
                textRenderX + ICON_WIDTH,
                textRenderY + FONT_RENDER_SIZE * 2
            );

            //绘制剩余时间
            font.drawColored(batch, this.displayDurationText,
                textRenderX + ICON_WIDTH,
                textRenderY + FONT_RENDER_SIZE - 2
            );
        }
    }

    public NinePatch getBackground () {
        return this.background;
    }

    public EffectUI setBackground (NinePatch background) {
        this.background = background;
        return this;
    }

    public FontHolder getFontHolder () {
        return this.fontHolder;
    }

    public EffectUI setFontHolder (FontHolder fontHolder) {
        this.fontHolder = fontHolder;
        return this;
    }

    public StatusEffect getStatusEffect () {
        return this.statusEffect;
    }

    /**
     * 设置要被显示的状态效果
     * */
    public EffectUI setStatusEffect (StatusEffect statusEffect) {
        this.statusEffect = statusEffect;
        //根据状态效果的id来设置文本的key
        this.setEffectText(Text.ofEffect(statusEffect.getId()));
        return this;
    }

    public StatusEffect.Data getEffectData () {
        return this.statusEffectData;
    }

    /**
     * 设置状态效果的数据
     * */
    public EffectUI setEffectData (StatusEffect.Data data) {
        if (data != null) {
            this.statusEffectData = data;
        }
        return this;
    }

    public Text getEffectText () {
        return this.effectText;
    }

    public EffectUI setEffectText (Text effectText) {
        if (effectText != null) this.effectText = effectText;
        return this;
    }

    public Text getEffectDurationText () {
        return effectDurationText;
    }

    public EffectUI setEffectDurationText (Text effectDurationText) {
        if (effectDurationText != null) this.effectDurationText = effectDurationText;
        return this;
    }
}
