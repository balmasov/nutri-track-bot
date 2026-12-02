package com.nutritrack.bot.service.step;

import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

/**
 * One state of the per-user dialog state machine. Each implementation declares the {@link UserStep}
 * it handles via {@link #step()}; {@code StepFactoryImpl} builds its lookup table from that.
 * To add a multi-step dialog: add {@code UserStep} values and one {@code @Component} per value.
 */
public interface StepService extends StepState {

    SendMessage doStep(User user, CustomUpdate update);
}
