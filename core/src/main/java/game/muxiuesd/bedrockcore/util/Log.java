package game.muxiuesd.bedrockcore.util;

import com.badlogic.gdx.Gdx;

/**
 * 日志工具类
 * */
public class Log {

    /**
     * @param objTag 作为tag的对象，获取对象的类名当tag
     * */
    public static void print (Object objTag, String message) {
        print(objTag.getClass().getName(), message);
    }

    public static void print(String tag, String message) {
        Gdx.app.log(tag, message);
    }

    public static void error (String tag, String message) {
        Gdx.app.error(tag, "[!错误!]" + message);
    }

    public static void error (String tag, String message, Throwable error) {
        Gdx.app.error(tag, message, error);
    }
}
