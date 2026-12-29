package ttk.muxiuesd.command;

import java.util.List;
import java.util.Objects;

/**
 * 一个命令参数的统一描述：用法名称、必填/可选、说明和候选来源。
 * 用法名称直接决定显示文本：必填 {<name>}、可选 {[name]}、字面量 {value}。
 */
public final class CommandParameter {
    private final String name;
    private final boolean required;
    private final boolean literal;
    private final String description;
    private final SuggestionProvider suggestionProvider;

    private CommandParameter (String name, boolean required, boolean literal, String description,
                              SuggestionProvider suggestionProvider) {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("parameter name must not be blank");
        this.name = name;
        this.required = required;
        this.literal = literal;
        this.description = description == null ? "" : description;
        this.suggestionProvider = Objects.requireNonNull(suggestionProvider, "suggestionProvider");
    }

    public static CommandParameter required (String name, String description, SuggestionProvider suggestionProvider) {
        return new CommandParameter(name, true, false, description, suggestionProvider);
    }

    public static CommandParameter optional (String name, String description, SuggestionProvider suggestionProvider) {
        return new CommandParameter(name, false, false, description, suggestionProvider);
    }

    /** 关键字参数没有尖括号或方括号；候选和 Tab 确认的值就是它自身。 */
    public static CommandParameter literal (String value, String description) {
        return new CommandParameter(value, true, true, description, (context, precedingArguments, currentArgument) ->
            SuggestionProvider.matchesPrefix(value, currentArgument)
                ? List.of(new CommandSuggestion(value, description))
                : List.of());
    }

    public List<CommandSuggestion> getSuggestions (CommandContext context, List<String> precedingArguments,
                                                   String currentArgument) {
        List<CommandSuggestion> offered = this.suggestionProvider.getSuggestions(context, precedingArguments, currentArgument);
        return offered == null ? List.of() : offered;
    }

    public String getDisplayText () {
        if (this.literal) return this.name;
        return this.required ? "<" + this.name + ">" : "[" + this.name + "]";
    }

    public String getName () {
        return this.name;
    }

    public boolean isRequired () {
        return this.required;
    }

    public boolean isLiteral () {
        return this.literal;
    }

    public String getDescription () {
        return this.description;
    }

    /** 没有候选来源的参数（如坐标、数量）直接输入；其余为空列表时可提示没有匹配项。 */
    public boolean hasSuggestionSource () {
        return this.suggestionProvider != SuggestionProvider.NONE;
    }
}
