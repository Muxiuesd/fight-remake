package game.muxiuesd.bedrockcore.font;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import ttk.muxiuesd.id.Identifier;

/**
 * 游戏中的字体持有者。
 * <p>每种字体只生成一个固定栅格大小的 {@link BitmapFont}。界面需要的实际显示大小由
 * {@link ttk.muxiuesd.util.TextUtil#useFont(FontHolder, float)} 设置到字体数据上，
 * 不再按字号生成多份字体缓存。这样同一份字体度量会随缩放同步更新，不会出现栅格字号与
 * 排版字号混用的问题。</p>
 */
public class FontHolder {
    private final Identifier identifier;
    private final FreeTypeFontGenerator generator;
    private final int rasterSize;
    private BitmapFont font;

    /**
     * @param rasterSize 栅格字形大小（像素），必须大于 0
     */
    public FontHolder (Identifier identifier, FreeTypeFontGenerator generator, int rasterSize) {
        if (rasterSize <= 0) throw new IllegalArgumentException("rasterSize must be positive");
        this.identifier = identifier;
        this.generator = generator;
        this.rasterSize = rasterSize;
    }

    /** 这一个字体持有者共享的栅格字体。首次使用时生成。 */
    public BitmapFont getFont () {
        if (this.font == null) {
            if (this.generator == null) {
                throw new IllegalStateException("无法获取id为：" + this.identifier.getID() + " 的字体！！！");
            }

            FreeTypeFontGenerator.FreeTypeFontParameter parameter = new FreeTypeFontGenerator.FreeTypeFontParameter();
            parameter.genMipMaps = false;
            parameter.magFilter = Texture.TextureFilter.Nearest;
            parameter.minFilter = Texture.TextureFilter.Nearest;
            parameter.incremental = true;
            parameter.size = this.rasterSize;

            // 设置阴影
            parameter.shadowOffsetX = 1; // 阴影横向偏移
            parameter.shadowOffsetY = 1; // 阴影纵向偏移
            parameter.shadowColor = new Color(0, 0, 0, 0.50f); // 阴影颜色（黑色，50%不透明度）

            this.font = this.generator.generateFont(parameter);
        }
        return this.font;
    }

    /** 生成栅格字形时使用的像素大小；实际显示大小通过 TextUtil 的字体作用域设置。 */
    public int getRasterSize () {
        return this.rasterSize;
    }

    public Identifier getIdentifier () {
        return this.identifier;
    }
}
