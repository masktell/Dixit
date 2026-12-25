// Valeurs attendues relevées sur les claviers réels, indépendamment du script qui produit les tables.
#include <layouts.h>
#include <unity.h>

using namespace dixit;

enum { FR = 1, BE, US, US_INTL, UK };

void setUp() {}
void tearDown() {}

static void expectKey(uint8_t layout, uint32_t character, KeyStroke first, KeyStroke second = {0, 0}) {
  const LayoutEntry* entry = findCharacter(layout, character);
  TEST_ASSERT_NOT_NULL(entry);
  TEST_ASSERT_EQUAL_HEX8(first.modifiers, entry->first.modifiers);
  TEST_ASSERT_EQUAL_HEX8(first.usage, entry->first.usage);
  TEST_ASSERT_EQUAL_HEX8(second.modifiers, entry->second.modifiers);
  TEST_ASSERT_EQUAL_HEX8(second.usage, entry->second.usage);
}

void test_known_layouts() {
  TEST_ASSERT_FALSE(isKnownLayout(0));
  for (uint8_t id = 1; id <= 5; id++) TEST_ASSERT_TRUE(isKnownLayout(id));
  TEST_ASSERT_FALSE(isKnownLayout(6));
  TEST_ASSERT_NULL(findCharacter(0, 'a'));
  TEST_ASSERT_NULL(findCharacter(6, 'a'));
}

void test_every_layout_types_all_ascii() {
  for (uint8_t id = 1; id <= 5; id++)
    for (uint32_t c = 0x20; c < 0x7F; c++) TEST_ASSERT_NOT_NULL(findCharacter(id, c));
}

void test_azerty_france() {
  expectKey(FR, 'a', {0, 0x14});
  expectKey(FR, 'M', {MOD_SHIFT, 0x33});
  expectKey(FR, '1', {MOD_SHIFT, 0x1E});
  expectKey(FR, 0xE9, {0, 0x1F});         // é : touche 2
  expectKey(FR, 0xE7, {0, 0x26});         // ç : touche 9
  expectKey(FR, '@', {MOD_ALTGR, 0x27});  // AltGr+0
  expectKey(FR, 0x20AC, {MOD_ALTGR, 0x08});
  expectKey(FR, '<', {0, 0x64});
  expectKey(FR, 0xEA, {0, 0x2F}, {0, 0x08});          // ê : ^ puis e
  expectKey(FR, 0xCB, {MOD_SHIFT, 0x2F}, {MOD_SHIFT, 0x08});  // Ë : ¨ puis E
}

void test_dead_key_alone_is_followed_by_space() {
  expectKey(FR, '~', {MOD_ALTGR, 0x1F}, {0, 0x2C});
  expectKey(US_INTL, '\'', {0, 0x34}, {0, 0x2C});
}

void test_azerty_belgium() {
  expectKey(BE, 'a', {0, 0x14});
  expectKey(BE, '@', {MOD_ALTGR, 0x1F});  // AltGr+2
  expectKey(BE, ')', {0, 0x2D});
  expectKey(BE, '-', {0, 0x2E});
  expectKey(BE, '=', {0, 0x38});
}

void test_qwerty_us() {
  expectKey(US, 'a', {0, 0x04});
  expectKey(US, '@', {MOD_SHIFT, 0x1F});
  expectKey(US, '\'', {0, 0x34});
  TEST_ASSERT_NULL(findCharacter(US, 0xE9));
}

void test_qwerty_us_international() {
  expectKey(US_INTL, 0xE8, {0, 0x35}, {0, 0x08});     // è : ` puis e
  expectKey(US_INTL, 0xE9, {MOD_ALTGR, 0x08});        // é : AltGr+e
}

void test_qwerty_uk() {
  expectKey(UK, '"', {MOD_SHIFT, 0x1F});
  expectKey(UK, '@', {MOD_SHIFT, 0x34});
  expectKey(UK, 0xA3, {MOD_SHIFT, 0x20});  // £ : Maj+3
  expectKey(UK, '#', {0, 0x31});
  expectKey(UK, 0x20AC, {MOD_ALTGR, 0x21});
}

void test_missing_characters() {
  TEST_ASSERT_NULL(findCharacter(FR, 0xC9));     // É
  TEST_ASSERT_NULL(findCharacter(FR, 0x1F600));  // hors des 16 bits
}

int main() {
  UNITY_BEGIN();
  RUN_TEST(test_known_layouts);
  RUN_TEST(test_every_layout_types_all_ascii);
  RUN_TEST(test_azerty_france);
  RUN_TEST(test_dead_key_alone_is_followed_by_space);
  RUN_TEST(test_azerty_belgium);
  RUN_TEST(test_qwerty_us);
  RUN_TEST(test_qwerty_us_international);
  RUN_TEST(test_qwerty_uk);
  RUN_TEST(test_missing_characters);
  return UNITY_END();
}
