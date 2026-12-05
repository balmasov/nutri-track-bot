package com.nutritrack.bot.service.factory.impl;

import com.nutritrack.bot.repository.model.Command;
import com.nutritrack.bot.service.factory.CommandHandlerFactory;
import com.nutritrack.bot.service.step.CommandHandler;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Component
public class CommandHandlerFactoryImpl implements CommandHandlerFactory {

    private final Map<Command, CommandHandler> commandsMap = new EnumMap<>(Command.class);

    public CommandHandlerFactoryImpl(List<CommandHandler> handlers) {
        for (CommandHandler handler : handlers) {
            CommandHandler previous = commandsMap.put(handler.command(), handler);
            if (previous != null) {
                throw new IllegalStateException("Two CommandHandler beans for command " + handler.command() + ": "
                        + previous.getClass().getName() + " and " + handler.getClass().getName());
            }
        }
        List<Command> missing = Arrays.stream(Command.values())
                .filter(command -> !commandsMap.containsKey(command))
                .toList();
        if (!missing.isEmpty()) {
            throw new IllegalStateException("No CommandHandler bean for commands: " + missing);
        }
    }

    @Override
    public CommandHandler getHandler(Command command) {
        return commandsMap.get(command);
    }
}
