package com.nutritrack.bot.config;

public enum MessageKey {
    COOKING_OR_EATING("cooking_or_eating"),
    COOKING("cooking"),
    EATING("eating"),
    SELECT_FOOD_ITEM("select_food_item"),
    FOOD_INFO("food_info"),
    NAME_OF_FOOD_YOU_ARE_COOKING("name_of_food_you_are_cooking"),
    NO_FOOD_FOUND("no_food_found"),
    HOW_MANY_GRAMS_OF_RAW_FOOD("how_many_grams_of_raw_food"),
    HOW_MANY_GRAMS_OF_COOKED_FOOD("how_many_grams_of_cooked_food"),
    COOKED_FOOD_INFO("cooked_food_info"),
    HOW_MANY_YOU_EAT("how_many_you_eat"),
    YOU_NEED_X_GRAM("you_need_x_gram"),
    CANSEL_COMMAND_MSG("cansel_command_msg"),
    USER_ERR_MSG("user_err_msg"),
    SERVER_ERR_MSG("server_err_msg"),
    MSG_TO_DEV("msg_to_dev"),
    UPDATE_MSG("update_msg"),
    UNKNOWN_MSG_TYPE("unknown_msg_type"),
    NUMBER_FORMAT_WRONG_INPUT_GUESS("number_format_wrong_input_guess"),
    NUMBER_FORMAT_WRONG_INPUT("number_format_wrong_input"),
    START_COMMAND_MSG("start_command_msg"),
    YOUR_CHOICE_WAS("your_choice_was"),
    CHOSE_KEYBOARD_OPTION("chose_keyboard_option"),
    HELP_MESSAGE("help_message"),
    DELETE_ONE_OR_ALL_FOOD_MESSAGE("delete_food_message"),
    DELETE_ALL_BUTTON("delete_all"),
    ONE_FOOD_WAS_DELETED("food_was_deleted"),
    ALL_FOOD_WAS_DELETED("all_food_was_deleted"),
    FOOD_USAGE("food_usage"),
    FOOD_RESULTS("food_results"),
    FOOD_NOT_FOUND("food_not_found"),
    FOOD_TAG_RAW("food_tag_raw"),
    FOOD_TAG_DRY("food_tag_dry"),
    FOOD_TAG_COOKED("food_tag_cooked"),
    FOOD_TAG_PREPARED("food_tag_prepared"),
    FOOD_TAG_PACKAGED("food_tag_packaged"),
    FOOD_CARD_BRAND("food_card_brand"),
    FOOD_CARD_STATE("food_card_state"),
    FOOD_CARD_PER_100("food_card_per_100"),
    FOOD_CARD_PER_PORTION("food_card_per_portion"),
    FOOD_CARD_PER_SERVING("food_card_per_serving"),
    FOOD_CARD_NUTRIENTS("food_card_nutrients"),
    FOOD_CARD_SOURCE("food_card_source"),
    FOOD_CARD_BARCODE("food_card_barcode"),
    FOOD_CARD_NOT_FOUND("food_card_not_found"),
    FOOD_OFF_ATTRIBUTION("food_off_attribution"),
    FOOD_CARD_PER_OFF_SERVING("food_card_per_off_serving"),
    FOOD_KCAL("food_kcal"),
    FOOD_UNIT_G("food_unit_g"),
    FOOD_UNIT_ML("food_unit_ml"),
    FOOD_BARCODE_NOT_FOUND("food_barcode_not_found"),
    FOOD_SOURCE_FDC_FOUNDATION("food_source_fdc_foundation"),
    FOOD_SOURCE_FDC_SR_LEGACY("food_source_fdc_sr_legacy"),
    FOOD_SOURCE_FDC_FNDDS("food_source_fdc_fndds"),
    FOOD_SOURCE_FDC_BRANDED("food_source_fdc_branded"),
    FOOD_SOURCE_OFF("food_source_off"),
    FOOD_CONFIDENCE_HIGH("food_confidence_high"),
    FOOD_CONFIDENCE_MEDIUM("food_confidence_medium"),
    FOOD_CONFIDENCE_LOW("food_confidence_low");

    private final String key;

    MessageKey(String key) {
        this.key = key;
    }

    public String getKey() {
        return key;

    }
}
