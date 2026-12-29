package ttk.muxiuesd.command;

import java.util.Objects;

/** 一个可被 Tab 确认的候选完整值，以及可选的候选说明。 */
public record CommandSuggestion (String value, String description) {
    public CommandSuggestion {
        Objects.requireNonNull(value, "value must not be null");
        if (value.isBlank()) throw new IllegalArgumentException("suggestion value must not be blank");
        description = description == null ? "" : description;
    }

    public static CommandSuggestion of (String value) {
        return new CommandSuggestion(value, "");
    }
}
