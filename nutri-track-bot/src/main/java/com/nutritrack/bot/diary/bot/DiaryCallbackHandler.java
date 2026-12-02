package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.core.CallbackHandler;
import com.nutritrack.bot.diary.DiaryRepository;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.model.DiaryEntry;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.entity_service.user_service.UserService;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Buttons of the today screen, entry editor, Undo, copy and save ({@code diary:<action>:<id>}). */
@Component
public class DiaryCallbackHandler implements CallbackHandler {

    private final DiaryService diary;
    private final DiaryRepository repository;
    private final DiaryBotService screens;
    private final UserProfileService profiles;
    private final UserService users;
    private final DiaryTexts t;
    private final CountCaloriesBot bot;

    public DiaryCallbackHandler(DiaryService diary, DiaryRepository repository, DiaryBotService screens,
                                UserProfileService profiles, UserService users, DiaryTexts t, CountCaloriesBot bot) {
        this.diary = diary;
        this.repository = repository;
        this.screens = screens;
        this.profiles = profiles;
        this.users = users;
        this.t = t;
        this.bot = bot;
    }

    @Override
    public String feature() {
        return DiaryBotService.FEATURE;
    }

    @Override
    public Optional<SendMessage> handle(User user, CustomUpdate update, CallbackData data) {
        long userId = update.getTelegramUser().getId();
        UserProfile profile = profiles.getOrCreate(userId);
        Locale locale = update.getLocale();
        long chatId = update.getChatId();
        String id = data.id();
        switch (data.action()) {
            case DiaryBotService.DAY -> CallbackIds.date(id)
                    .ifPresent(date -> edit(update, screens.day(profile, locale, date)));
            case DiaryBotService.EDIT -> CallbackIds.date(id)
                    .ifPresent(date -> edit(update, screens.editList(profile, locale, date)));
            case DiaryBotService.ENTRY -> data.idAsLong().ifPresent(entryId -> showEntry(update, profile,
                    diary.entry(userId, entryId)));
            case DiaryBotService.GRAMS -> CallbackIds.idAnd(id).ifPresent(p -> showEntry(update, profile,
                    diary.adjustGrams(userId, p.id(), parseDouble(p.suffix()))));
            case DiaryBotService.MEAL -> CallbackIds.idAnd(id).ifPresent(p -> Meal.fromCode(p.suffix())
                    .ifPresent(meal -> showEntry(update, profile, diary.changeMeal(userId, p.id(), meal))));
            case DiaryBotService.DELETE -> data.idAsLong().ifPresent(entryId -> {
                LocalDate date = diary.delete(userId, entryId).map(DiaryEntry::localDate)
                        .orElse(profile.today(diary.clock()));
                edit(update, screens.day(profile, locale, date));
            });
            case DiaryBotService.UNDO -> {
                List<DiaryEntry> undone = data.idAsLong().map(batch -> diary.undo(userId, batch)).orElse(List.of());
                if (undone.isEmpty()) {
                    return Optional.of(Screen.text(t.msg(MessageKey.UNDO_EXPIRED, locale, DiaryService.UNDO_MINUTES))
                            .send(chatId));
                }
                edit(update, screens.undone(profile, locale, undone));
            }
            case DiaryBotService.SAVE -> CallbackIds.date(id).ifPresent(date -> edit(update,
                    screens.chooseMeal(profile, locale, date, DiaryBotService.SAVE_MEAL, MessageKey.TODAY_CHOOSE_MEAL_TO_SAVE)));
            case DiaryBotService.SAVE_MEAL -> {
                return CallbackIds.dateMeal(id).map(dm -> askSavedMealName(user, update, dm));
            }
            case DiaryBotService.COPY_MEAL_MENU -> CallbackIds.date(id).ifPresent(date -> edit(update,
                    screens.chooseMeal(profile, locale, date, DiaryBotService.COPY_MEAL, MessageKey.TODAY_CHOOSE_MEAL_TO_COPY)));
            case DiaryBotService.COPY_MEAL -> {
                return CallbackIds.dateMeal(id).map(dm -> logged(profile, locale, chatId,
                        diary.copyToToday(userId, dm.date(), dm.meal(), dm.meal())));
            }
            case DiaryBotService.COPY_DAY -> {
                return CallbackIds.date(id).map(date -> logged(profile, locale, chatId,
                        diary.copyToToday(userId, date, null, null)));
            }
            default -> {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    private SendMessage logged(UserProfile profile, Locale locale, long chatId, Optional<DiaryService.Logged> logged) {
        return logged.map(l -> screens.confirmation(profile, locale, l))
                .orElseGet(() -> Screen.text(t.msg(MessageKey.COPY_NOTHING, locale)))
                .send(chatId);
    }

    private SendMessage askSavedMealName(User user, CustomUpdate update, CallbackIds.DateMeal dm) {
        long userId = update.getTelegramUser().getId();
        Locale locale = update.getLocale();
        long foods = diary.day(userId, dm.date()).stream()
                .filter(e -> e.meal() == dm.meal() && e.foodId() != null && e.grams() != null)
                .count();
        if (foods == 0) {
            return Screen.text(t.msg(MessageKey.SAVE_MEAL_EMPTY, locale)).send(update.getChatId());
        }
        repository.setPendingSave(userId, dm.date(), dm.meal());
        users.setStep(user, UserStep.SAVED_MEAL_NAMING);
        users.update(user);
        return Screen.text(t.msg(MessageKey.SAVE_MEAL_ASK_NAME, locale, t.meal(dm.meal(), locale), foods))
                .send(update.getChatId());
    }

    private void showEntry(CustomUpdate update, UserProfile profile, Optional<DiaryEntry> entry) {
        Screen screen = entry.map(e -> screens.entryEditor(profile, update.getLocale(), e))
                .orElseGet(() -> screens.day(profile, update.getLocale(), profile.today(diary.clock())));
        edit(update, screen);
    }

    private void edit(CustomUpdate update, Screen screen) {
        bot.execute(screen.edit(update.getChatId(), update.getCallbackQuery().getMessage().getMessageId()));
    }

    private static double parseDouble(String text) {
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
