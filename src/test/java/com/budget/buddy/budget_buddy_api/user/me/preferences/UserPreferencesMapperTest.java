package com.budget.buddy.budget_buddy_api.user.me.preferences;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;

@DisplayName("UserPreferencesMapper Unit Tests")
class UserPreferencesMapperTest {

  private final UserPreferencesMapper mapper = new UserPreferencesMapperImpl();

  @Test
  @DisplayName(
      "toPage should throw UnsupportedOperationException — preferences is a singleton resource")
  void toPage_ShouldThrow() {
    var emptyPage = Page.<UserPreferencesEntity>empty();
    assertThatThrownBy(() -> mapper.toPage(emptyPage))
        .isInstanceOf(UnsupportedOperationException.class)
        .hasMessageContaining("singleton resource");
  }
}
