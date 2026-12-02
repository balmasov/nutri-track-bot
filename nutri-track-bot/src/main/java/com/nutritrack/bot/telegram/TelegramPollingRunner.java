package com.nutritrack.bot.telegram;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutritrack.bot.core.UpdateDispatcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.telegram.telegrambots.meta.TelegramBotsApi;
import org.telegram.telegrambots.meta.api.methods.GetMe;
import org.telegram.telegrambots.meta.api.methods.commands.SetMyCommands;
import org.telegram.telegrambots.meta.api.methods.menubutton.SetChatMenuButton;
import org.telegram.telegrambots.meta.api.methods.updates.DeleteWebhook;
import org.telegram.telegrambots.meta.api.objects.commands.BotCommand;
import org.telegram.telegrambots.meta.api.objects.menubutton.MenuButtonWebApp;
import org.telegram.telegrambots.meta.bots.AbsSender;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException;
import org.telegram.telegrambots.meta.generics.BotSession;
import org.telegram.telegrambots.updatesreceivers.DefaultBotSession;

import java.io.InputStream;
import java.util.List;

/**
 * Starts long polling once the application context is ready and stops it first on shutdown
 * (before the chat executor drains in-flight updates).
 * <p>
 * Startup sequence:
 * <ol>
 *     <li>{@code getMe} — validates BOT_TOKEN and resolves the bot username if BOT_USERNAME is blank;</li>
 *     <li>{@code deleteWebhook} — while a webhook is set (as for the previous serverless deployment)
 *         {@code getUpdates} returns 409. Pending updates are kept;</li>
 *     <li>{@code setMyCommands} from {@code commands.json};</li>
 *     <li>{@code setChatMenuButton} with the Mini App, only when {@code MINIAPP_URL} is configured (otherwise the
 *         menu button is left as it is, e.g. as set in BotFather);</li>
 *     <li>start the long-polling session.</li>
 * </ol>
 */
public class TelegramPollingRunner implements SmartLifecycle {

    private static final Logger logger = LoggerFactory.getLogger(TelegramPollingRunner.class);

    private final BotProperties properties;
    private final AbsSender sender;
    private final UpdateDispatcher dispatcher;
    private final ObjectMapper objectMapper;

    private final MenuButtonWebApp miniAppButton;

    private volatile BotSession session;

    public TelegramPollingRunner(BotProperties properties,
                                 AbsSender sender,
                                 UpdateDispatcher dispatcher,
                                 ObjectMapper objectMapper) {
        this(properties, sender, dispatcher, objectMapper, null);
    }

    /** @param miniAppButton the "Open app" menu button, or null when no Mini App URL is configured */
    public TelegramPollingRunner(BotProperties properties,
                                 AbsSender sender,
                                 UpdateDispatcher dispatcher,
                                 ObjectMapper objectMapper,
                                 MenuButtonWebApp miniAppButton) {
        this.properties = properties;
        this.sender = sender;
        this.dispatcher = dispatcher;
        this.objectMapper = objectMapper;
        this.miniAppButton = miniAppButton;
    }

    @Override
    public void start() {
        String username = prepare();

        try {
            TelegramBotsApi api = new TelegramBotsApi(DefaultBotSession.class);
            session = api.registerBot(new NutriTrackPollingBot(properties.token(), username, dispatcher));
            logger.info("Long polling started for @{}", username);
        } catch (TelegramApiException e) {
            throw new IllegalStateException("Could not start Telegram long polling", e);
        }
    }

    /** Steps 1–3 of the startup sequence; returns the bot username. */
    String prepare() {
        String username = resolveUsername();
        deleteWebhook();
        registerCommands();
        registerMiniAppButton();
        return username;
    }

    @Override
    public void stop() {
        BotSession current = session;
        if (current != null && current.isRunning()) {
            logger.info("Stopping Telegram long polling");
            current.stop();
        }
        session = null;
    }

    @Override
    public boolean isRunning() {
        BotSession current = session;
        return current != null && current.isRunning();
    }

    private String resolveUsername() {
        try {
            String username = sender.execute(new GetMe()).getUserName();
            if (properties.username() != null && !properties.username().isBlank()
                    && !properties.username().equalsIgnoreCase(username)) {
                logger.warn("BOT_USERNAME={} but the token belongs to @{}; using @{}",
                        properties.username(), username, username);
            }
            return username;
        } catch (TelegramApiRequestException e) {
            if (Integer.valueOf(401).equals(e.getErrorCode()) || Integer.valueOf(404).equals(e.getErrorCode())) {
                throw new BotConfigurationException("Telegram rejected BOT_TOKEN (" + e.getApiResponse() + ").",
                        "Check BOT_TOKEN in .env; get a valid token from @BotFather.", e);
            }
            throw new IllegalStateException("Telegram getMe failed: " + e.getMessage(), e);
        } catch (TelegramApiException e) {
            throw new IllegalStateException("Telegram getMe failed (is api.telegram.org reachable?)", e);
        }
    }

    private void deleteWebhook() {
        try {
            DeleteWebhook deleteWebhook = new DeleteWebhook();
            deleteWebhook.setDropPendingUpdates(false);
            sender.execute(deleteWebhook);
            logger.info("Webhook deleted (if one was set); pending updates kept");
        } catch (TelegramApiException e) {
            throw new IllegalStateException("Telegram deleteWebhook failed", e);
        }
    }

    private void registerMiniAppButton() {
        if (miniAppButton == null) {
            return;
        }
        try {
            // Without chat_id: the default menu button of all private chats.
            SetChatMenuButton set = new SetChatMenuButton();
            set.setMenuButton(miniAppButton);
            sender.execute(set);
            logger.info("Mini App menu button set to {}", miniAppButton.getWebAppInfo().getUrl());
        } catch (Exception e) {
            // Not fatal: chat flows never need the Mini App.
            logger.error("Couldn't set the Mini App menu button", e);
        }
    }

    private void registerCommands() {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("commands.json")) {
            if (in == null) {
                logger.warn("commands.json not found; bot commands menu not updated");
                return;
            }
            List<BotCommand> commands = objectMapper.readValue(in, new TypeReference<>() {
            });
            SetMyCommands setMyCommands = new SetMyCommands();
            setMyCommands.setCommands(commands);
            sender.execute(setMyCommands);
            logger.info("Registered {} bot commands", commands.size());
        } catch (Exception e) {
            // Not fatal: the bot works without the commands menu.
            logger.error("Couldn't register bot commands", e);
        }
    }
}
