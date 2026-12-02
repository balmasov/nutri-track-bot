package com.nutritrack.bot.food.search;

import com.nutritrack.bot.food.model.PrepState;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SearchQueryTest {

    @Test
    void stateWordsBecomeAPreference() {
        SearchQuery query = SearchQuery.parse("Rice, cooked");
        assertThat(query.text()).isEqualTo("rice");
        assertThat(query.head()).isEqualTo("rice");
        assertThat(query.desiredState()).isEqualTo(PrepState.COOKED);
        assertThat(query.nameHint()).isEqualTo("cooked");
    }

    @Test
    void russianStateWordsAndYo() {
        SearchQuery query = SearchQuery.parse("Гречка варёная");
        assertThat(query.text()).isEqualTo("гречка");
        assertThat(query.desiredState()).isEqualTo(PrepState.COOKED);
        assertThat(query.nameHint()).isEqualTo("boiled");

        SearchQuery raw = SearchQuery.parse("куриная грудка сырая");
        assertThat(raw.text()).isEqualTo("куриная грудка");
        assertThat(raw.tokens()).containsExactly("куриная", "грудка");
        assertThat(raw.desiredState()).isEqualTo(PrepState.RAW);
    }

    @Test
    void qualifiersTheQueryMentionsAreNotPenalized() {
        assertThat(FoodSearchRepository.qualifierRegex(SearchQuery.parse("egg")))
                .startsWith("\\m(dried|").contains("|canned|").endsWith(")\\M");
        assertThat(FoodSearchRepository.qualifierRegex(SearchQuery.parse("dried apricots"))).doesNotContain("dried");
        assertThat(FoodSearchRepository.qualifierRegex(SearchQuery.parse("tomato soup"))).doesNotContain("|soup|");
    }

    @Test
    void packagedKeyword() {
        SearchQuery query = SearchQuery.parse("packaged raisins");
        assertThat(query.packaged()).isTrue();
        assertThat(query.text()).isEqualTo("raisins");
    }

    @Test
    void aLoneStateWordIsSearchedLiterally() {
        SearchQuery query = SearchQuery.parse("raw");
        assertThat(query.text()).isEqualTo("raw");
        assertThat(query.desiredState()).isNull();
    }

    @Test
    void emptyQuery() {
        assertThat(SearchQuery.parse("  ,. ").isEmpty()).isTrue();
        assertThat(SearchQuery.parse(null).isEmpty()).isTrue();
    }
}
