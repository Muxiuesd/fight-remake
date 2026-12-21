package ttk.muxiuesd.world.entity.player;

import game.muxiuesd.bedrockcore.serialization.Codec;

/**
 * 玩家的游戏模式
 * <p>
 * 默认是生存模式；存档中缺失该字段时也按生存模式处理
 */
public enum GameMode {
    SURVIVAL("survival", "生存模式"),
    CREATIVE("creative", "创造模式");

    public static final Codec<GameMode> CODEC = Codec.STRING.xmap(
        GameMode::fromId,
        GameMode::getId
    );

    private final String id;
    private final String displayName;

    GameMode (String id, String displayName) {
        this.id = id;
        this.displayName = displayName;
    }

    public String getId () {
        return this.id;
    }

    public String getDisplayName () {
        return this.displayName;
    }

    /**
     * 按存档字符串解析模式，无法识别的值回退为生存模式
     */
    public static GameMode fromId (String id) {
        if (id != null) {
            for (GameMode mode : values()) {
                if (mode.id.equals(id)) return mode;
            }
        }
        return SURVIVAL;
    }
}
