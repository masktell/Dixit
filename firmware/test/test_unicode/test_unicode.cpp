#include <unicode.h>
#include <unity.h>

#include <cstring>

using namespace dixit;

void setUp() {}
void tearDown() {}

static bool valid(const char* text) { return isValidUtf8(reinterpret_cast<const uint8_t*>(text), strlen(text)); }

static void expectDecoded(const char* text, uint32_t expected) {
  uint32_t character = 0;
  TEST_ASSERT_EQUAL(strlen(text), decodeUtf8(reinterpret_cast<const uint8_t*>(text), strlen(text), character));
  TEST_ASSERT_EQUAL_HEX32(expected, character);
}

void test_decodes_one_to_four_bytes() {
  expectDecoded("a", 'a');
  expectDecoded("\xC3\xA9", 0xE9);
  expectDecoded("\xE2\x82\xAC", 0x20AC);
  expectDecoded("\xF0\x9F\x98\x80", 0x1F600);
}

void test_accepts_valid_text() {
  TEST_ASSERT_TRUE(valid(""));
  TEST_ASSERT_TRUE(valid("d\xC3\xA9j\xC3\xA0 \xE2\x82\xAC \xF0\x9F\x98\x80"));
}

void test_rejects_invalid_text() {
  TEST_ASSERT_FALSE(valid("\xC3"));              // coupé
  TEST_ASSERT_FALSE(valid("ab\xE2\x82"));        // coupé
  TEST_ASSERT_FALSE(valid("\xA9"));              // suite sans début
  TEST_ASSERT_FALSE(valid("\xC3(")); 
  TEST_ASSERT_FALSE(valid("\xC0\xAF"));          // forme trop longue
  TEST_ASSERT_FALSE(valid("\xE0\x80\xAF"));      // forme trop longue
  TEST_ASSERT_FALSE(valid("\xED\xA0\x80"));      // demi-codet UTF-16
  TEST_ASSERT_FALSE(valid("\xF4\x90\x80\x80"));  // au-delà d'Unicode
  TEST_ASSERT_FALSE(valid("\xFF"));
}

void test_compose() {
  TEST_ASSERT_EQUAL_HEX32(0xE9, compose('e', 0x301));
  TEST_ASSERT_EQUAL_HEX32(0xC0, compose('A', 0x300));
  TEST_ASSERT_EQUAL_HEX32(0xEE, compose('i', 0x302));
  TEST_ASSERT_EQUAL_HEX32(0xF1, compose('n', 0x303));
  TEST_ASSERT_EQUAL_HEX32(0xEB, compose('e', 0x308));
  TEST_ASSERT_EQUAL_HEX32(0xE5, compose('a', 0x30A));
  TEST_ASSERT_EQUAL_HEX32(0xE7, compose('c', 0x327));
  TEST_ASSERT_EQUAL_HEX32(0x161, compose('s', 0x30C));
  TEST_ASSERT_EQUAL_HEX32(0, compose('e', 'e'));
  TEST_ASSERT_EQUAL_HEX32(0, compose('b', 0x301));
}

void test_without_accent() {
  TEST_ASSERT_EQUAL_HEX32('E', withoutAccent(0xC9));
  TEST_ASSERT_EQUAL_HEX32('c', withoutAccent(0xE7));
  TEST_ASSERT_EQUAL_HEX32(0, withoutAccent('e'));
}

void test_windows_1252() {
  TEST_ASSERT_EQUAL_UINT8(201, toWindows1252(0xC9));
  TEST_ASSERT_EQUAL_UINT8(156, toWindows1252(0x153));   // œ
  TEST_ASSERT_EQUAL_UINT8(140, toWindows1252(0x152));   // Œ
  TEST_ASSERT_EQUAL_UINT8(128, toWindows1252(0x20AC));  // €
  TEST_ASSERT_EQUAL_UINT8(146, toWindows1252(0x2019));  // ’
  TEST_ASSERT_EQUAL_UINT8(0, toWindows1252('a'));
  TEST_ASSERT_EQUAL_UINT8(0, toWindows1252(0x81));
  TEST_ASSERT_EQUAL_UINT8(0, toWindows1252(0x2265));    // ≥
}

int main() {
  UNITY_BEGIN();
  RUN_TEST(test_decodes_one_to_four_bytes);
  RUN_TEST(test_accepts_valid_text);
  RUN_TEST(test_rejects_invalid_text);
  RUN_TEST(test_compose);
  RUN_TEST(test_without_accent);
  RUN_TEST(test_windows_1252);
  return UNITY_END();
}
