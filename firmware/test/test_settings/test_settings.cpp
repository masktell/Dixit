#include <settings.h>
#include <unity.h>

using namespace dixit;

void setUp() {}
void tearDown() {}

void test_defaults() {
  uint8_t out[SETTINGS_SIZE];
  encodeSettings(Settings(), out);
  const uint8_t expected[] = {1, 1, 1, 30};
  TEST_ASSERT_EQUAL_UINT8_ARRAY(expected, out, SETTINGS_SIZE);
}

void test_decodes_valid_settings() {
  Settings s;
  const uint8_t data[] = {1, 5, 2, 100};
  TEST_ASSERT_TRUE(decodeSettings(data, sizeof data, s));
  TEST_ASSERT_EQUAL_UINT8(5, s.layout);
  TEST_ASSERT_TRUE(s.system == System::Other);
  TEST_ASSERT_EQUAL_UINT8(100, s.delayMs);
}

void test_refuses_invalid_settings_and_keeps_previous_ones() {
  const uint8_t invalid[][SETTINGS_SIZE] = {{2, 1, 1, 30}, {1, 0, 1, 30}, {1, 6, 1, 30},  {1, 1, 0, 30},
                                            {1, 1, 3, 30}, {1, 1, 1, 4},  {1, 1, 1, 101}};
  Settings s;
  s.layout = 3;
  for (const auto& data : invalid) {
    TEST_ASSERT_FALSE(decodeSettings(data, sizeof data, s));
    TEST_ASSERT_EQUAL_UINT8(3, s.layout);
    TEST_ASSERT_EQUAL_UINT8(30, s.delayMs);
  }
  const uint8_t tooLong[] = {1, 1, 1, 30, 0};
  TEST_ASSERT_FALSE(decodeSettings(tooLong, 3, s));
  TEST_ASSERT_FALSE(decodeSettings(tooLong, 5, s));
}

int main() {
  UNITY_BEGIN();
  RUN_TEST(test_defaults);
  RUN_TEST(test_decodes_valid_settings);
  RUN_TEST(test_refuses_invalid_settings_and_keeps_previous_ones);
  return UNITY_END();
}
