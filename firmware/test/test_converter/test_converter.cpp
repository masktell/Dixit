#include <converter.h>
#include <unity.h>

#include <initializer_list>

using namespace dixit;

enum { FR = 1, BE, US, US_INTL, UK };
constexpr uint8_t KP0 = 0x62, KP1 = 0x59, KP2 = 0x5A, KP5 = 0x5D, KP6 = 0x5E;

void setUp() {}
void tearDown() {}

static void expectReports(uint32_t character, uint8_t layout, System system,
                          std::initializer_list<KeyStroke> expected, bool keypad = false) {
  Sequence s;
  TEST_ASSERT_TRUE(convert(character, layout, system, s) == Outcome::Typed);
  TEST_ASSERT_EQUAL(expected.size(), s.count);
  size_t i = 0;
  for (const KeyStroke& e : expected) {
    TEST_ASSERT_EQUAL_HEX8_MESSAGE(e.modifiers, s.reports[i].modifiers, "modificateurs");
    TEST_ASSERT_EQUAL_HEX8_MESSAGE(e.usage, s.reports[i].usage, "touche");
    i++;
  }
  TEST_ASSERT_EQUAL(keypad, s.usesKeypad);
}

void test_direct_key() {
  expectReports('a', FR, System::Windows, {{0, 0x14}, {0, 0}});
  expectReports('A', FR, System::Windows, {{MOD_SHIFT, 0x14}, {0, 0}});
}

void test_dead_key() {
  expectReports(0xEA, FR, System::Windows, {{0, 0x2F}, {0, 0}, {0, 0x08}, {0, 0}});
}

void test_alt_code_on_windows() {
  // É = Alt+0201
  expectReports(0xC9, FR, System::Windows,
                {{MOD_ALT, 0}, {MOD_ALT, KP0}, {MOD_ALT, 0}, {MOD_ALT, KP2}, {MOD_ALT, 0}, {MOD_ALT, KP0},
                 {MOD_ALT, 0}, {MOD_ALT, KP1}, {MOD_ALT, 0}, {0, 0}},
                true);
  // œ = Alt+0156
  expectReports(0x153, FR, System::Windows,
                {{MOD_ALT, 0}, {MOD_ALT, KP0}, {MOD_ALT, 0}, {MOD_ALT, KP1}, {MOD_ALT, 0}, {MOD_ALT, KP5},
                 {MOD_ALT, 0}, {MOD_ALT, KP6}, {MOD_ALT, 0}, {0, 0}},
                true);
}

void test_replacement_on_other_systems() {
  expectReports(0xC9, FR, System::Other, {{MOD_SHIFT, 0x08}, {0, 0}});               // É → E
  expectReports(0x153, FR, System::Other, {{0, 0x12}, {0, 0}, {0, 0x08}, {0, 0}});   // œ → oe
  expectReports(0x2019, FR, System::Other, {{0, 0x21}, {0, 0}});                     // ’ → '
  expectReports(0xAB, FR, System::Other, {{0, 0x20}, {0, 0}});                       // « → "
  expectReports(0x2026, US, System::Other, {{0, 0x37}, {0, 0}, {0, 0x37}, {0, 0}, {0, 0x37}, {0, 0}});
  expectReports(0x202F, FR, System::Other, {{0, 0x2C}, {0, 0}});                     // espace fine
}

void test_replacement_on_windows_outside_1252() {
  expectReports(0x2265, US, System::Windows, {{MOD_SHIFT, 0x37}, {0, 0}, {0, 0x2E}, {0, 0}});  // ≥ → >=
}

void test_replacement_can_use_dead_keys() {
  // ′ → ' puis espace sur le clavier international
  expectReports(0x2032, US_INTL, System::Other, {{0, 0x34}, {0, 0}, {0, 0x2C}, {0, 0}});
}

void test_enter_and_tab() {
  expectReports('\n', FR, System::Windows, {{0, 0x28}, {0, 0}});
  expectReports('\t', FR, System::Windows, {{0, 0x2B}, {0, 0}});
}

void test_control_and_invisible_characters_are_skipped() {
  Sequence s;
  for (uint32_t c : {0x00u, 0x08u, 0x1Bu, 0x7Fu, 0x85u, 0xADu, 0x200Bu, 0x200Du, 0xFE0Fu, 0xFEFFu}) {
    TEST_ASSERT_TRUE(convert(c, FR, System::Windows, s) == Outcome::Skipped);
    TEST_ASSERT_EQUAL(0, s.count);
  }
}

void test_unsupported_characters() {
  Sequence s;
  for (uint32_t c : {0x1F600u, 0x4E2Du, 0x301u}) {
    TEST_ASSERT_TRUE(convert(c, FR, System::Windows, s) == Outcome::Unsupported);
    TEST_ASSERT_EQUAL(0, s.count);
  }
}

void test_sequence_is_reset_between_characters() {
  Sequence s;
  convert(0xC9, FR, System::Windows, s);
  convert('a', FR, System::Windows, s);
  TEST_ASSERT_EQUAL(2, s.count);
  TEST_ASSERT_FALSE(s.usesKeypad);
}

void test_french_text_works_on_every_layout_and_system() {
  const uint32_t letters[] = {0xE0, 0xE2, 0xE7, 0xE8, 0xE9, 0xEA, 0xEB, 0xEE, 0xEF, 0xF4, 0xF9, 0xFB, 0xFC, 0xFF,
                              0xC0, 0xC2, 0xC7, 0xC8, 0xC9, 0xCA, 0xCB, 0xCE, 0xCF, 0xD4, 0xD9, 0xDB, 0xDC, 0x178,
                              0x153, 0x152, 0xE6, 0xC6, 0xAB, 0xBB, 0x2018, 0x2019, 0x201C, 0x201D, 0x2013, 0x2014,
                              0x2026, 0x20AC, 0xB0, 0xB2, 0xB3, 0xB5, 0xA0, 0x202F, 0xD7, 0xF7, 0xB1};
  for (uint8_t layout = 1; layout <= 5; layout++)
    for (System system : {System::Windows, System::Other})
      for (uint32_t c : letters) {
        Sequence s;
        TEST_ASSERT_TRUE(convert(c, layout, system, s) == Outcome::Typed);
        const KeyStroke& last = s.reports[s.count - 1];
        TEST_ASSERT_EQUAL_HEX8(0, last.modifiers | last.usage);
      }
}

int main() {
  UNITY_BEGIN();
  RUN_TEST(test_direct_key);
  RUN_TEST(test_dead_key);
  RUN_TEST(test_alt_code_on_windows);
  RUN_TEST(test_replacement_on_other_systems);
  RUN_TEST(test_replacement_on_windows_outside_1252);
  RUN_TEST(test_replacement_can_use_dead_keys);
  RUN_TEST(test_enter_and_tab);
  RUN_TEST(test_control_and_invisible_characters_are_skipped);
  RUN_TEST(test_unsupported_characters);
  RUN_TEST(test_sequence_is_reset_between_characters);
  RUN_TEST(test_french_text_works_on_every_layout_and_system);
  return UNITY_END();
}
