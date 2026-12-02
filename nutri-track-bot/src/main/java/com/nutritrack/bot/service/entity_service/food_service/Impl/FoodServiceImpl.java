package com.nutritrack.bot.service.entity_service.food_service.Impl;

import com.nutritrack.bot.exception.NoEntityFoundException;
import com.nutritrack.bot.repository.FoodRepo;
import com.nutritrack.bot.repository.model.Food;
import com.nutritrack.bot.repository.model.FoodState;
import com.nutritrack.bot.service.entity_service.food_service.FoodService;
import org.springframework.stereotype.Component;

import java.math.BigInteger;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Component
public class FoodServiceImpl implements FoodService {

    private final FoodRepo foodRepository;

    public FoodServiceImpl(FoodRepo foodRepository) {
        this.foodRepository = foodRepository;
    }

    @Override
    public void save(Food food) {
        if (Objects.isNull(food.getUserId())) {
            throw new RuntimeException("User id can't be null");
        }
        foodRepository.save(food);
    }

    @Override
    public void update(Food food) {
        if (Objects.isNull(food.getId()) || Objects.isNull(food.getUserId())) {
            throw new IllegalArgumentException("Food id and user id can't be null");
        }

        foodRepository.update(food);
    }

    @Override
    public Food getCookingFoodById(BigInteger userId) {
        List<Food> foods = foodRepository.getCookingFood(userId)
                .orElseThrow(() -> new NoEntityFoundException("No Preparing food was found"));

        if (foods.size() > 1) {
            throw new RuntimeException("User can have only one Cooking Food");
        }

        return foods.get(0);
    }

    @Override
    public Food getFoodByNameAndUserId(String name, BigInteger userId) {
        return foodRepository.getFood(name, userId)
                .orElseThrow(() -> new NoEntityFoundException("No food was found by name: %s", name))
                .get(0);
    }

    @Override
    public Food getUserCalculationFood(BigInteger userId) {
        return foodRepository.getCalculationFood(userId)
                .orElseThrow(() -> new NoEntityFoundException("No food was found"))
                .get(0);
    }

    @Override
    public void deleteCookingFoodByUserId(BigInteger userId) {
        foodRepository.deleteCookingFood(userId);
    }

    @Override
    public Optional<List<Food>> getCookedFoodByUserId(BigInteger userId) {

        return foodRepository.geCookedFood(userId);
    }

    @Override
    public Food getFoodById(Long foodId) {
        return foodRepository.getFood(foodId)
                .orElseThrow(() -> new NoEntityFoundException("No food was found by id: " + foodId));
    }

    @Override
    public Food setState(Food food, FoodState foodState) {
        if (food == null) {
            throw new IllegalArgumentException("User cannot be null");
        }
        if (foodState == null) {
            throw new IllegalArgumentException("UserStep cannot be null");
        }

        food.setState(foodState);
        return food;
    }

    @Override
    public Optional<Food> getProcessedFoodByUserId(BigInteger id) {
        return foodRepository.getProcessedFoodByUserId(id);
    }

    @Override
    public Optional<List<Food>> getUsersFood(BigInteger id) {
        return foodRepository.getUsersFood(id);
    }

    @Override
    public String deleteFood(Long foodId) {
        List<Food> foods = foodRepository.deleteFood(foodId);

        if (foods == null || foods.isEmpty()) {
            throw new RuntimeException("foods list is null after deletion");
        }

        return foods.get(0).getName();
    }

    @Override
    public void deleteUserFood(BigInteger userId) {
        foodRepository.deleteUserFood(userId);
    }
}
