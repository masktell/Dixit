#include <keys.h>
#include <unity.h>

#include <initializer_list>

using namespace dixit;

enum { FR = 1, US = 3 };
constexpr uint8_t CTRL = 0x01, WINDOWS = 0x08;

void setUp() {}
void tearDown() {}

static void expectReports(KeyReader& reader, uint32_t character, uint8_t layout, bool additive,
                          std::initializer_list<KeyStroke> expected) {
  Sequence s;
  const KeyReader::Result result = reader.read(character, layout, System::Windows, s);
  TEST_ASSERT_TRUE(result.outcome == Outcome::Typed);
  TEST_ASSERT_EQUAL(additive, result.additive);
  TEST_ASSERT_EQUAL(expected.size(), s.count);
  size_t i = 0;
  for (const KeyStroke& e : expected) {
    TEST_ASSERT_EQUAL_HEX8_MESSAGE(e.modifiers, s.reports[i].modifiers, "modificateurs");
    TEST_ASSERT_EQUAL_HEX8_MESSAGE(e.usage, s.reports[i].usage, "touche");
    i++;
  }
}

static void expectNothing(KeyReader& reader, uint32_t character, Outcome outcome) {
  Sequence s;
  TEST_ASSERT_TRUE(reader.read(character, FR, System::Windows, s).outcome == outcome);
  TEST_ASSERT_EQUAL(0, s.count);
}

void test_key_with_modifiers() {
  KeyReader reader;
  expectReports(reader, 0x10054C, FR, true, {{CTRL | MOD_ALT, 0x4C}, {0, 0}});  // Ctrl+Alt+Suppr
  expectReports(reader, 0x100029, FR, true, {{0, 0x29}, {0, 0}});               // Échap
}

void test_modifier_alone() {
  KeyReader reader;
  expectReports(reader, 0x100800, FR, true, {{WINDOWS, 0}, {0, 0}});
}

void test_shortcut_follows_the_layout() {
  KeyReader reader;
  expectNothing(reader, 0xF0001, Outcome::Skipped);
  expectReports(reader, 'a', FR, true, {{CTRL, 0x14}, {0, 0}});
  expectNothing(reader, 0xF0001, Outcome::Skipped);
  expectReports(reader, 'a', US, true, {{CTRL, 0x04}, {0, 0}});
}

// En AZERTY, un chiffre demande Maj ; le raccourci porte sur la touche.
void test_shortcut_with_a_digit_leaves_shift_out() {
  KeyReader reader;
  expectNothing(reader, 0xF0001, Outcome::Skipped);
  expectReports(reader, '1', FR, true, {{CTRL, 0x1E}, {0, 0}});
}

void test_prefix_applies_once() {
  KeyReader reader;
  expectNothing(reader, 0xF0001, Outcome::Skipped);
  expectReports(reader, 'a', FR, true, {{CTRL, 0x14}, {0, 0}});
  expectReports(reader, 'a', FR, false, {{0, 0x14}, {0, 0}});
}

void test_reset_forgets_the_prefix() {
  KeyReader reader;
  expectNothing(reader, 0xF0001, Outcome::Skipped);
  reader.reset();
  expectReports(reader, 'a', FR, false, {{0, 0x14}, {0, 0}});
}

void test_no_shortcut_without_a_single_key() {
  KeyReader reader;
  for (uint32_t character : {0xEAu, 0xC9u}) {  // ê : touche morte ; É : code Alt
    expectNothing(reader, 0xF0001, Outcome::Skipped);
    expectNothing(reader, character, Outcome::Unsupported);
  }
  expectReports(reader, 'a', FR, false, {{0, 0x14}, {0, 0}});
}

void test_ordinary_text_is_unchanged() {
  KeyReader reader;
  for (uint32_t character : {(uint32_t)'a', (uint32_t)'\n', 0xEAu, 0xC9u, 0x1F600u}) {
    Sequence expected, s;
    const Outcome outcome = convert(character, FR, System::Windows, expected);
    const KeyReader::Result result = reader.read(character, FR, System::Windows, s);
    TEST_ASSERT_TRUE(result.outcome == outcome);
    TEST_ASSERT_FALSE(result.additive);
    TEST_ASSERT_EQUAL(expected.count, s.count);
    TEST_ASSERT_EQUAL(expected.usesKeypad, s.usesKeypad);
    if (s.count) TEST_ASSERT_EQUAL_MEMORY(expected.reports, s.reports, s.count * sizeof(KeyStroke));
  }
}

static void expectHeld(KeyStroke expected, KeyStroke actual) {
  TEST_ASSERT_EQUAL_HEX8(expected.modifiers, actual.modifiers);
  TEST_ASSERT_EQUAL_HEX8(expected.usage, actual.usage);
}

void test_held_modifiers() {
  expectHeld({MOD_ALT, 0x2B}, withHeld({0, 0x2B}, MOD_ALT, true));  // Alt verrouillé, puis Tab
  expectHeld({MOD_ALT, 0}, withHeld({0, 0}, MOD_ALT, true));        // Alt reste enfoncé
  expectHeld({0, 0x14}, withHeld({0, 0x14}, CTRL, false));          // texte dicté : jamais un raccourci
}

int main() {
  UNITY_BEGIN();
  RUN_TEST(test_key_with_modifiers);
  RUN_TEST(test_modifier_alone);
  RUN_TEST(test_shortcut_follows_the_layout);
  RUN_TEST(test_shortcut_with_a_digit_leaves_shift_out);
  RUN_TEST(test_prefix_applies_once);
  RUN_TEST(test_reset_forgets_the_prefix);
  RUN_TEST(test_no_shortcut_without_a_single_key);
  RUN_TEST(test_ordinary_text_is_unchanged);
  RUN_TEST(test_held_modifiers);
  return UNITY_END();
}
