package ttk.muxiuesd.system;

import com.aliasifkhan.hackLights.HackLight;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.Array;
import ttk.muxiuesd.Fight;
import ttk.muxiuesd.interfaces.render.IWorldParticleRender;
import ttk.muxiuesd.render.camera.PlayerCamera;
import ttk.muxiuesd.render.fix.FightHackLightEngine;
import ttk.muxiuesd.resource.Resource;
import ttk.muxiuesd.system.abs.WorldSystem;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.light.PointLight;
import ttk.muxiuesd.world.particle.abs.Particle;
import ttk.muxiuesd.world.particle.abs.ShinyParticle;

/**
 * 光源系统
 */
public class LightSystem extends WorldSystem implements IWorldParticleRender {
    public static final int MAX_LIGHTS = 256;
    private int lightSize = 0;
    private TimeSystem timeSystem;
    private final Resource<TextureRegion> lightResource;

    private static final Color DAY_COLOR = new Color(1.0f, 0.98f, 0.9f, 1f);    // 浅黄色（白天）
    private static final Color NIGHT_COLOR = new Color(0.04f, 0.06f, 0.12f, 1f);  // 深蓝色（夜晚）
    private static final Color DUSK_COLOR = new Color(0.82f, 0.42f, 0.2f, 1f);    // 黄昏橙红色
    private static final Color DAWN_INDIGO_COLOR = new Color(0.12f, 0.15f, 0.3f, 1f); // 清晨靛蓝微光
    private static final Color DAWN_ROSE_COLOR = new Color(0.72f, 0.48f, 0.42f, 1f);   // 清晨粉橘朝霞
    private final Color ambientColor = new Color();
    private FightHackLightEngine lightEngine;
    private HackLight[] lights;

    public LightSystem(World world) {
        super(world);
        this.lightResource = Resource.ofTextureRegion(
            Fight.ID("light"), "texture/light/light.png");
    }

    @Override
    public void initialize() {
        this.lightEngine = new FightHackLightEngine();
        this.lights = new HackLight[MAX_LIGHTS];
        TextureRegion lightRegion = this.lightResource.get();
        for (int i = 0; i < this.lights.length; i++) {
            this.lights[i] = new HackLight(lightRegion, 1, 1, 1, 1);
            this.lights[i].setScale(0);
            this.lightEngine.addLight(this.lights[i]);
        }
        this.lightEngine.update(640, 480);
        this.timeSystem = getWorld().getSystem(TimeSystem.class);
    }

    @Override
    public void batchRender (Batch batch) {
        //this.afterProcess();
    }

    @Override
    public void shapeRender (ShapeRenderer shapeRenderer) {
        //this.afterProcess();
    }

    @Override
    public int getRenderPriority() {
        return 200;
    }

    /**
     * 收集所有的发光粒子的数据
     */
    public void useLight(Array<? extends Particle> particleArray) {
        for (Particle particle : particleArray) {
            if (particle instanceof ShinyParticle) {
                ShinyParticle sp = (ShinyParticle) particle;
                this.useLight(sp.getLight());
            }
        }
    }

    /**
     * 应用一个光源
     */
    public void useLight(PointLight light) {
        //在这一帧里收集调用该方法的y所有光源数据
        if (this.lightSize < MAX_LIGHTS) {
            this.lights[this.lightSize].setScale(0.02f * light.getIntensity());
            this.lights[this.lightSize].setOriginBasedPosition(light.getPosition().x, light.getPosition().y);
            this.lights[this.lightSize].setColor(light.getColor());
            this.lightSize++;
        }
    }

    /**
     * 处理光照，必须在GUI渲染之前调用
     * */
    public void afterProcess() {
        this.updateAmbientColor();
        this.lightEngine.setAmbientLightColor(this.ambientColor);
        this.lightEngine.draw(PlayerCamera.INSTANCE.getCamera().combined);
        for (HackLight light : lights) {
            light.setScale(0);
        }
        this.lightSize = 0;
    }

    /**
     * 按当前时段与时段内进度计算环境色（世界整体乘色）
     * */
    private void updateAmbientColor() {
        float progress = this.timeSystem.getPhaseProgress();
        switch (this.timeSystem.getPhase()) {
            case DAY:
                this.ambientColor.set(DAY_COLOR);
                break;
            case DUSK:
                // 前一半：白天 → 橙红晚霞；后一半：橙红晚霞 → 夜晚
                if (progress < 0.5f) {
                    this.lerpSmooth(DAY_COLOR, DUSK_COLOR, progress * 2f);
                } else {
                    this.lerpSmooth(DUSK_COLOR, NIGHT_COLOR, (progress - 0.5f) * 2f);
                }
                break;
            case NIGHT:
                this.ambientColor.set(NIGHT_COLOR);
                break;
            case DAWN:
                // 夜晚 → 靛蓝微光 → 粉橘朝霞 → 白天
                if (progress < 1f / 3f) {
                    this.lerpSmooth(NIGHT_COLOR, DAWN_INDIGO_COLOR, progress * 3f);
                } else if (progress < 2f / 3f) {
                    this.lerpSmooth(DAWN_INDIGO_COLOR, DAWN_ROSE_COLOR, (progress - 1f / 3f) * 3f);
                } else {
                    this.lerpSmooth(DAWN_ROSE_COLOR, DAY_COLOR, (progress - 2f / 3f) * 3f);
                }
                break;
        }
    }

    /**
     * 按 smoothstep 曲线在两个颜色间平滑插值，结果写入 ambientColor
     * */
    private void lerpSmooth(Color from, Color to, float u) {
        float t = MathUtils.clamp(u, 0f, 1f);
        float s = t * t * (3f - 2f * t);
        this.ambientColor.set(
            from.r + (to.r - from.r) * s,
            from.g + (to.g - from.g) * s,
            from.b + (to.b - from.b) * s,
            1f);
    }
}
