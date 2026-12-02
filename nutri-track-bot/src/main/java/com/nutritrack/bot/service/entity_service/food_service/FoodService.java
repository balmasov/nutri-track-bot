package com.nutritrack.bot.service.entity_service.food_service;

import com.nutritrack.bot.repository.model.Food;
import com.nutritrack.bot.repository.model.FoodState;

import java.math.BigInteger;
import java.util.List;
import java.util.Optional;

public interface FoodService {

    void save(Food food);

    void update(Food food);

    Food getCookingFoodById(BigInteger userId);

    Food getFoodByNameAndUserId(String name, BigInteger userId);

    Food getUserCalculationFood(BigInteger id);

    void deleteCookingFoodByUserId(BigInteger userId);

    Optional<List<Food>> getCookedFoodByUserId(BigInteger userId);

    Food getFoodById(Long foodId);

    Food setState(Food food, FoodState foodState);

    Optional<Food> getProcessedFoodByUserId(BigInteger id);

    Optional<List<Food>> getUsersFood(BigInteger id);

    String deleteFood(Long foodId);

    void deleteUserFood(BigInteger userId);
}
