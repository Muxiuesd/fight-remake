package ttk.muxiuesd.command;

import java.util.ArrayList;
import java.util.List;

/**
 * 聊天输入框的纯命令补全状态机，不依赖图形库，也不持有输入框。
 * refresh 读取文本和光标并重算当前命令参数、候选及替换范围；
 * 上/下键只移动候选高亮，Tab 才通过 confirm 返回替换后的文本和光标；
 * Enter 提交、Esc 取消仍由原本的 ChatUIScreen/ChatSystem 流程处理。
 */
public final class CommandAssistant {
    private final CommandDispatcher dispatcher;
    private final CommandContext context;

    private String text = "";
    private int cursor;
    private boolean commandContext;
    private boolean rootContext;
    private RegisteredCommand registeredCommand;
    private List<String> argumentValues = List.of();
    private int argumentIndex = -1;
    private String currentArgument = "";
    private int replacementStart;
    private int replacementEnd;
    private List<CommandSuggestion> suggestions = List.of();
    private int selectedIndex = -1;

    public CommandAssistant (CommandDispatcher dispatcher, CommandContext context) {
        this.dispatcher = dispatcher;
        this.context = context;
    }

    /**
     * 输入文字或光标变化后调用。相同文本和光标重复调用不会重置候选高亮。
     * 只有去掉前导空白后第一个字符是 '/' 才进入命令上下文。
     */
    public void refresh (String newText, int newCursor) {
        String normalizedText = newText == null ? "" : newText;
        int normalizedCursor = Math.max(0, Math.min(newCursor, normalizedText.length()));
        if (normalizedText.equals(this.text) && normalizedCursor == this.cursor && this.stateInitialized) {
            return;
        }
        this.text = normalizedText;
        this.cursor = normalizedCursor;
        this.stateInitialized = true;
        this.clearAnalysis();

        int slashIndex = 0;
        while (slashIndex < this.text.length() && Character.isWhitespace(this.text.charAt(slashIndex))) slashIndex++;
        if (slashIndex >= this.text.length() || this.text.charAt(slashIndex) != '/' || this.cursor <= slashIndex) return;
        this.commandContext = true;

        List<Token> tokens = this.tokenizeAfterSlash(slashIndex);
        int tokenIndex = -1;
        for (int i = 0; i < tokens.size(); i++) {
            Token token = tokens.get(i);
            if (token.start <= this.cursor && this.cursor <= token.end) {
                tokenIndex = i;
                break;
            }
        }
        boolean insideToken = tokenIndex >= 0;
        if (!insideToken) {
            tokenIndex = 0;
            for (Token token : tokens) {
                if (token.end < this.cursor) tokenIndex++;
                else break;
            }
        }

        if (tokenIndex == 0) {
            this.analyzeRoot(tokens, slashIndex, insideToken);
            return;
        }
        this.analyzeArgument(tokens, tokenIndex);
    }

    private boolean stateInitialized;

    private List<Token> tokenizeAfterSlash (int slashIndex) {
        List<Token> tokens = new ArrayList<>();
        int index = slashIndex + 1;
        while (index < this.text.length()) {
            while (index < this.text.length() && Character.isWhitespace(this.text.charAt(index))) index++;
            if (index >= this.text.length()) break;
            int start = index;
            while (index < this.text.length() && !Character.isWhitespace(this.text.charAt(index))) index++;
            tokens.add(new Token(start, index));
        }
        return tokens;
    }

    private void analyzeRoot (List<Token> tokens, int slashIndex, boolean insideToken) {
        this.rootContext = true;
        if (!tokens.isEmpty()) {
            Token token = tokens.get(0);
            this.currentArgument = this.text.substring(token.start, token.end);
            this.replacementStart = token.start;
            this.replacementEnd = token.end;

            // 命令名已完整且光标恰在末尾时，直接进入第一个参数的候选；Tab 会自动补空格。
            RegisteredCommand command = this.dispatcher.getCommand(this.currentArgument);
            if (insideToken && command != null && this.cursor == token.end && token.end == this.text.length()
                && !command.getParameters().isEmpty()) {
                this.rootContext = false;
                this.registeredCommand = command;
                this.argumentIndex = 0;
                this.argumentValues = List.of();
                this.currentArgument = "";
                this.replacementStart = this.cursor;
                this.replacementEnd = this.cursor;
                this.updateSuggestions();
                return;
            }
        } else {
            this.replacementStart = Math.max(this.cursor, slashIndex + 1);
            this.replacementEnd = this.replacementStart;
            this.currentArgument = "";
        }
        this.suggestions = this.dispatcher.getRootSuggestions(this.currentArgument);
        this.selectedIndex = this.suggestions.isEmpty() ? -1 : 0;
    }

    private void analyzeArgument (List<Token> tokens, int tokenIndex) {
        Token commandToken = tokens.get(0);
        this.registeredCommand = this.dispatcher.getCommand(this.text.substring(commandToken.start, commandToken.end));
        this.rootContext = false;
        this.argumentIndex = tokenIndex - 1;
        List<String> values = new ArrayList<>();
        for (int i = 1; i < tokens.size(); i++) {
            Token token = tokens.get(i);
            values.add(this.text.substring(token.start, token.end));
        }
        this.argumentValues = List.copyOf(values);

        //光标在一段空白上时属于后面那个尚未改动的词，确认时替换该词而不是在其前面再插一份。
        if (tokenIndex < tokens.size()) {
            Token token = tokens.get(tokenIndex);
            this.replacementStart = token.start;
            this.replacementEnd = token.end;
            this.currentArgument = this.text.substring(token.start, token.end);
        } else {
            this.replacementStart = this.cursor;
            this.replacementEnd = this.cursor;
            this.currentArgument = "";
        }
        this.updateSuggestions();
    }

    private void updateSuggestions () {
        this.suggestions = List.of();
        this.selectedIndex = -1;
        if (this.registeredCommand == null) return;
        List<CommandParameter> parameters = this.registeredCommand.getParameters();
        if (this.argumentIndex < 0 || this.argumentIndex >= parameters.size()) return;
        List<String> preceding = this.argumentIndex == 0
            ? List.of() : this.argumentValues.subList(0, Math.min(this.argumentIndex, this.argumentValues.size()));
        List<CommandSuggestion> offered = parameters.get(this.argumentIndex)
            .getSuggestions(this.context, preceding, this.currentArgument);
        if (offered == null) return;

        // 防御重复候选；候选值始终保持提供者返回的完整写法。
        List<CommandSuggestion> unique = new ArrayList<>();
        for (CommandSuggestion suggestion : offered) {
            if (suggestion == null) continue;
            boolean duplicate = false;
            for (CommandSuggestion existing : unique) {
                if (existing.value().equals(suggestion.value())) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) unique.add(suggestion);
        }
        this.suggestions = List.copyOf(unique);
        this.selectedIndex = this.suggestions.isEmpty() ? -1 : 0;
    }

    /** 向上/向下移动高亮并首尾循环；没有候选时返回 false 且不改变输入文字。 */
    public boolean moveSelection (int step) {
        if (this.suggestions.isEmpty()) return false;
        int size = this.suggestions.size();
        if (this.selectedIndex < 0) this.selectedIndex = 0;
        else this.selectedIndex = Math.floorMod(this.selectedIndex + step, size);
        return true;
    }

    public boolean selectNext () {
        return this.moveSelection(1);
    }

    public boolean selectPrevious () {
        return this.moveSelection(-1);
    }

    /**
     * 确认当前高亮的候选，返回应写入输入框的完整文本与光标位置。
     * 没有可确认候选时返回 null。确认不是执行：调用方只更新文本框，不提交命令。
     */
    public CompletionResult confirm () {
        CommandSuggestion selected = this.getSelectedSuggestion();
        if (selected == null) return null;
        String value = selected.value();
        String prefix = this.text.substring(0, this.replacementStart);
        // 完整命令名后直接进入首个参数时，替换区间是命令名末尾的空区间；
        // Tab 填入参数值前必须先补一个空格，不能把命令名和参数值粘成一个词。
        if (this.argumentIndex == 0 && this.replacementStart == this.replacementEnd
            && !prefix.isEmpty() && !Character.isWhitespace(prefix.charAt(prefix.length() - 1))) {
            prefix += " ";
        }
        String newText = prefix + value + this.text.substring(this.replacementEnd);
        int newCursor = prefix.length() + value.length();

        if (this.shouldAdvanceAfter(value)) {
            if (newCursor < newText.length() && Character.isWhitespace(newText.charAt(newCursor))) {
                while (newCursor < newText.length() && Character.isWhitespace(newText.charAt(newCursor))) newCursor++;
            } else {
                newText = newText.substring(0, newCursor) + " " + newText.substring(newCursor);
                newCursor++;
            }
        }
        return new CompletionResult(newText, newCursor);
    }

    private boolean shouldAdvanceAfter (String confirmedValue) {
        if (this.rootContext) {
            RegisteredCommand command = this.dispatcher.getCommand(confirmedValue);
            return command != null && !command.getParameters().isEmpty();
        }
        if (this.registeredCommand == null) return false;
        return this.argumentIndex >= 0 && this.argumentIndex + 1 < this.registeredCommand.getParameters().size();
    }

    private void clearAnalysis () {
        this.commandContext = false;
        this.rootContext = false;
        this.registeredCommand = null;
        this.argumentValues = List.of();
        this.argumentIndex = -1;
        this.currentArgument = "";
        this.replacementStart = this.cursor;
        this.replacementEnd = this.cursor;
        this.suggestions = List.of();
        this.selectedIndex = -1;
    }

    public boolean isCommandContext () {
        return this.commandContext;
    }

    /** 当前是否正在输入 / 后面的命令名（而不是参数）。 */
    public boolean isRootContext () {
        return this.rootContext;
    }

    /** 当前命令的注册条目；命令名尚未匹配时为 null。 */
    public RegisteredCommand getRegisteredCommand () {
        return this.registeredCommand;
    }

    public boolean isUnknownCommand () {
        return this.commandContext && !this.rootContext && this.registeredCommand == null;
    }

    public boolean isExcessArguments () {
        return this.registeredCommand != null
            && this.argumentIndex >= this.registeredCommand.getParameters().size();
    }

    public int getArgumentIndex () {
        return this.argumentIndex;
    }

    public CommandParameter getCurrentParameter () {
        if (this.registeredCommand == null || this.argumentIndex < 0) return null;
        List<CommandParameter> parameters = this.registeredCommand.getParameters();
        return this.argumentIndex < parameters.size() ? parameters.get(this.argumentIndex) : null;
    }

    public boolean hasArgumentValue (int index) {
        return index >= 0 && index < this.argumentValues.size();
    }

    public List<CommandSuggestion> getSuggestions () {
        return this.suggestions;
    }

    public int getSelectedIndex () {
        return this.selectedIndex;
    }

    public CommandSuggestion getSelectedSuggestion () {
        return this.selectedIndex >= 0 && this.selectedIndex < this.suggestions.size()
            ? this.suggestions.get(this.selectedIndex) : null;
    }

    public String getCurrentArgument () {
        return this.currentArgument;
    }

    public int getReplacementStart () {
        return this.replacementStart;
    }

    public int getReplacementEnd () {
        return this.replacementEnd;
    }

    public String getText () {
        return this.text;
    }

    public int getCursor () {
        return this.cursor;
    }

    private record Token (int start, int end) {
    }

    /** Tab 确认后应替换到文本框的完整文本与光标位置。 */
    public record CompletionResult (String text, int cursor) {
    }
}
