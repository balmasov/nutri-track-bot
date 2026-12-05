package com.nutritrack.bot.telegram;

/**
 * Thrown at startup when the Telegram configuration is unusable (for example BOT_TOKEN is missing).
 * {@link BotConfigurationFailureAnalyzer} turns it into a short, readable startup error.
 */
public class BotConfigurationException extends RuntimeException {

    private final String action;

    public BotConfigurationException(String description, String action) {
        this(description, action, null);
    }

    public BotConfigurationException(String description, String action, Throwable cause) {
        super(description, cause);
        this.action = action;
    }

    public String getAction() {
        return action;
    }
}
