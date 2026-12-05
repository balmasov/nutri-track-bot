package com.nutritrack.bot.service.factory.impl;

import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.factory.StepFactory;
import com.nutritrack.bot.service.step.StepService;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Component
public class StepFactoryImpl implements StepFactory {

    private final Map<UserStep, StepService> serviceMap = new EnumMap<>(UserStep.class);

    public StepFactoryImpl(List<StepService> services) {
        for (StepService service : services) {
            StepService previous = serviceMap.put(service.step(), service);
            if (previous != null) {
                throw new IllegalStateException("Two StepService beans for step " + service.step() + ": "
                        + previous.getClass().getName() + " and " + service.getClass().getName());
            }
        }
        List<UserStep> missing = Arrays.stream(UserStep.values())
                .filter(step -> !serviceMap.containsKey(step))
                .toList();
        if (!missing.isEmpty()) {
            throw new IllegalStateException("No StepService bean for steps: " + missing);
        }
    }

    @Override
    public StepService getService(UserStep userStep) {
        return serviceMap.get(userStep);
    }
}
