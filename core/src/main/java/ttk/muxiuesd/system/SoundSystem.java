package ttk.muxiuesd.system;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import game.muxiuesd.bedrockcore.app.interfaces.audio.SpatialAudio;
import game.muxiuesd.bedrockcore.app.interfaces.audio.SpatialAudioSource;
import ttk.muxiuesd.audio.AudioHolder;
import ttk.muxiuesd.system.abs.WorldSystem;
import ttk.muxiuesd.system.game.SpatialAudioSystem;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.block.abs.Block;
import ttk.muxiuesd.world.block.abs.BlockEntity;
import ttk.muxiuesd.world.entity.abs.Entity;

/**
 * 游戏世界的空间音效系统
 * <p>
 * 只要是在游戏世界内播放的音效，就调用这个系统来播放。这里面调用播放的音频，出了游戏世界就不再播放，比如退出游戏世界后停止播放里面的一切音频。
 * */
public class SoundSystem extends WorldSystem {

    //正在播放的音效
    private Array<SpatialAudio> activeSounds;
    private Array<SpatialAudio> needRemoved;

    public SoundSystem (World world) {
        super(world);
    }

    @Override
    public void initialize () {
        this.activeSounds = new Array<>();
        this.needRemoved = new Array<>();
    }

    @Override
    public void update (float delta) {
        this.activeSounds.forEach( (audio) -> {
            if (!audio.isPlaying()) this.needRemoved.add(audio);
        });
        this.activeSounds.removeAll(this.needRemoved, true);
        this.needRemoved.clear();

        this.updateEnemySoundEffect(delta);
        this.updateEnvironmentalEffects(delta);
    }

    @Override
    public void dispose () {
        this.activeSounds.forEach(SpatialAudio::stop);
        this.activeSounds.clear();
    }

    /**
     * 播放方块类（方块 / 墙体 / 附着物）的放置音效
     * @param block 被放置的方块类
     * */
    public SpatialAudio playPutSound (Block block, float wx, float wy) {
        return this.playSpatialSound(block.getProperty().getSounds().put(), this.atPosition(wx, wy));
    }

    /**
     * 播放指定下标的放置音效
     * @param index 放置音效组内的下标
     * */
    public SpatialAudio playPutSound (Block block, float wx, float wy, int index) {
        return this.playSpatialSound(block.getProperty().getSounds().put(index), this.atPosition(wx, wy));
    }

    /**
     * 播放方块类（方块 / 墙体 / 附着物）的破坏音效
     * @param block 被破坏的方块类
     * */
    public SpatialAudio playDestroySound (Block block, float wx, float wy) {
        return this.playSpatialSound(block.getProperty().getSounds().destroy(), this.atPosition(wx, wy));
    }

    /**
     * 播放指定下标的破坏音效
     * @param index 破坏音效组内的下标
     * */
    public SpatialAudio playDestroySound (Block block, float wx, float wy, int index) {
        return this.playSpatialSound(block.getProperty().getSounds().destroy(index), this.atPosition(wx, wy));
    }

    /**
     * 一次性世界坐标音源（每次的破坏/放置位置都不同，不复用）
     * */
    private SpatialAudioSource atPosition (float wx, float wy) {
        Vector3 pos = new Vector3(wx, wy, 0);
        return () -> pos;
    }

    /**
     * 敌人音效
     * */
    private void updateEnemySoundEffect (float delta) {

    }

    /**
     * 环境音效
     * */
    private void updateEnvironmentalEffects (float delta) {

    }

    /**
     * 由实体来播放一个空间音效
     * @param audioHolder 音效的注册类
     * @param sounderEntity 发出声音的实体
     * */
    public SpatialAudio playSpatialSound (AudioHolder audioHolder, Entity<?> sounderEntity) {
        return this.playSpatialSound(audioHolder, sounderEntity.getSounder());
    }

    /**
     * 由方块实体来播放一个空间音效
     * @param audioHolder 音效的注册类
     * @param blockEntity 发出声音的方块实体
     * */
    public SpatialAudio playSpatialSound (AudioHolder audioHolder, BlockEntity blockEntity) {
        return this.playSpatialSound(audioHolder, blockEntity.getSounder());
    }

    /**
     * 播放一个空间音效
     * @param audioHolder 音效的注册类
     * @param source      声音源
     * */
    public SpatialAudio playSpatialSound (AudioHolder audioHolder, SpatialAudioSource source) {
        SpatialAudio audio = SpatialAudioSystem.getInstance().playAudio(audioHolder, source);
        this.activeSounds.add(audio);
        return audio;
    }

}
