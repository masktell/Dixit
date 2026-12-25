#include <locks.h>
#include <unity.h>

using namespace dixit;

constexpr uint8_t NUM = Locks::LED_NUM, CAPS = Locks::LED_CAPS;

void setUp() {}
void tearDown() {}

void test_nothing_before_the_computer_sends_its_leds() {
  Locks locks;
  TEST_ASSERT_EQUAL_HEX8(0, locks.beforeTyping(true));
  TEST_ASSERT_EQUAL_HEX8(0, locks.afterTyping());
}

void test_nothing_when_locks_are_already_right() {
  Locks locks;
  locks.setLeds(NUM);
  TEST_ASSERT_EQUAL_HEX8(0, locks.beforeTyping(true));
  TEST_ASSERT_EQUAL_HEX8(0, locks.afterTyping());
}

void test_caps_lock_is_released_then_restored() {
  Locks locks;
  locks.setLeds(NUM | CAPS);
  TEST_ASSERT_EQUAL_HEX8(KEY_CAPS_LOCK, locks.beforeTyping(false));
  locks.setLeds(NUM);
  TEST_ASSERT_EQUAL_HEX8(0, locks.beforeTyping(false));
  TEST_ASSERT_EQUAL_HEX8(KEY_CAPS_LOCK, locks.afterTyping());
  locks.setLeds(NUM | CAPS);
  TEST_ASSERT_EQUAL_HEX8(0, locks.afterTyping());
}

void test_num_lock_is_set_only_for_the_keypad_then_restored() {
  Locks locks;
  locks.setLeds(0);
  TEST_ASSERT_EQUAL_HEX8(0, locks.beforeTyping(false));
  TEST_ASSERT_EQUAL_HEX8(KEY_NUM_LOCK, locks.beforeTyping(true));
  locks.setLeds(NUM);
  TEST_ASSERT_EQUAL_HEX8(0, locks.beforeTyping(true));
  TEST_ASSERT_EQUAL_HEX8(KEY_NUM_LOCK, locks.afterTyping());
  locks.setLeds(0);
  TEST_ASSERT_EQUAL_HEX8(0, locks.afterTyping());
}

void test_both_locks() {
  Locks locks;
  locks.setLeds(CAPS);
  TEST_ASSERT_EQUAL_HEX8(KEY_CAPS_LOCK, locks.beforeTyping(true));
  locks.setLeds(0);
  TEST_ASSERT_EQUAL_HEX8(KEY_NUM_LOCK, locks.beforeTyping(true));
  locks.setLeds(NUM);
  TEST_ASSERT_EQUAL_HEX8(0, locks.beforeTyping(true));
  TEST_ASSERT_EQUAL_HEX8(KEY_CAPS_LOCK, locks.afterTyping());
  locks.setLeds(NUM | CAPS);
  TEST_ASSERT_EQUAL_HEX8(KEY_NUM_LOCK, locks.afterTyping());
  locks.setLeds(CAPS);
  TEST_ASSERT_EQUAL_HEX8(0, locks.afterTyping());
}

void test_restore_is_skipped_when_the_user_already_did_it() {
  Locks locks;
  locks.setLeds(NUM | CAPS);
  locks.beforeTyping(false);
  locks.setLeds(NUM);
  locks.setLeds(NUM | CAPS);
  TEST_ASSERT_EQUAL_HEX8(0, locks.afterTyping());
  locks.setLeds(NUM);
  TEST_ASSERT_EQUAL_HEX8(0, locks.afterTyping());
}

void test_gives_up_until_new_leds() {
  Locks locks;
  locks.setLeds(CAPS);
  locks.beforeTyping(true);
  locks.giveUp();
  TEST_ASSERT_EQUAL_HEX8(0, locks.beforeTyping(true));
  TEST_ASSERT_EQUAL_HEX8(0, locks.afterTyping());
  locks.setLeds(CAPS);
  TEST_ASSERT_EQUAL_HEX8(KEY_CAPS_LOCK, locks.beforeTyping(true));
}

void test_interrupted_restore_is_tried_again() {
  Locks locks;
  locks.setLeds(CAPS);
  locks.beforeTyping(true);
  locks.setLeds(0);
  locks.beforeTyping(true);
  locks.setLeds(NUM);
  TEST_ASSERT_EQUAL_HEX8(KEY_CAPS_LOCK, locks.afterTyping());
  TEST_ASSERT_EQUAL_HEX8(KEY_CAPS_LOCK, locks.afterTyping());
  locks.setLeds(NUM | CAPS);
  TEST_ASSERT_EQUAL_HEX8(KEY_NUM_LOCK, locks.afterTyping());
  TEST_ASSERT_EQUAL_HEX8(KEY_NUM_LOCK, locks.afterTyping());
  locks.setLeds(CAPS);
  TEST_ASSERT_EQUAL_HEX8(0, locks.afterTyping());
}

int main() {
  UNITY_BEGIN();
  RUN_TEST(test_nothing_before_the_computer_sends_its_leds);
  RUN_TEST(test_nothing_when_locks_are_already_right);
  RUN_TEST(test_caps_lock_is_released_then_restored);
  RUN_TEST(test_num_lock_is_set_only_for_the_keypad_then_restored);
  RUN_TEST(test_both_locks);
  RUN_TEST(test_restore_is_skipped_when_the_user_already_did_it);
  RUN_TEST(test_gives_up_until_new_leds);
  RUN_TEST(test_interrupted_restore_is_tried_again);
  return UNITY_END();
}
