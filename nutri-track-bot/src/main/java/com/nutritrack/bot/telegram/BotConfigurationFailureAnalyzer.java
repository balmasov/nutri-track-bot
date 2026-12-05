package com.nutritrack.bot.telegram;

import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

public class BotConfigurationFailureAnalyzer extends AbstractFailureAnalyzer<BotConfigurationException> {

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, BotConfigurationException cause) {
        return new FailureAnalysis(cause.getMessage(), cause.getAction(), cause);
    }
}
