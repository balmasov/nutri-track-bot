package com.nutritrack.bot.service.parser;

import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import org.telegram.telegrambots.meta.api.objects.Update;

public interface UpdateParser {

    CustomUpdate parse(Update update);
}
