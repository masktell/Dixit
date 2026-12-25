#include <panel.h>
#include <unity.h>

using namespace dixit;
using Event = Button::Event;

void setUp() {}
void tearDown() {}

struct Counts {
  int shorts = 0, longs = 0;
};

// Maintient l'état du bouton de « from » à « to », en l'interrogeant toutes les 5 ms.
static void hold(Button& button, bool pressed, uint32_t from, uint32_t to, Counts& counts) {
  const uint32_t duration = to - from;  // juste même si l'horloge repasse à zéro
  for (uint32_t elapsed = 0; elapsed < duration; elapsed += 5) {
    const Event e = button.update(pressed, from + elapsed);
    if (e == Event::Short) counts.shorts++;
    if (e == Event::Long) counts.longs++;
  }
}

static void expectPress(uint32_t start, uint32_t duration, int shorts, int longs) {
  Button button;
  Counts counts;
  hold(button, false, start - 100, start, counts);
  hold(button, true, start, start + duration, counts);
  hold(button, false, start + duration, start + duration + 200, counts);
  TEST_ASSERT_EQUAL(shorts, counts.shorts);
  TEST_ASSERT_EQUAL(longs, counts.longs);
}

void test_short_press() { expectPress(1000, 200, 1, 0); }
void test_bounce_is_ignored() { expectPress(1000, 15, 0, 0); }
void test_hesitant_press_does_nothing() { expectPress(1000, 5000, 0, 0); }
void test_long_press_is_sent_once() { expectPress(1000, 15000, 0, 1); }
void test_clock_overflow() { expectPress(0xFFFFFFFF - 50, 200, 1, 0); }

void test_long_press_is_sent_before_release() {
  Button button;
  Counts counts;
  hold(button, true, 1000, 1000 + Button::LONG_MS + 10, counts);
  TEST_ASSERT_EQUAL(1, counts.longs);
}

void test_two_presses() {
  Button button;
  Counts counts;
  hold(button, true, 1000, 1200, counts);
  hold(button, false, 1200, 1400, counts);
  hold(button, true, 1400, 1600, counts);
  hold(button, false, 1600, 1800, counts);
  TEST_ASSERT_EQUAL(2, counts.shorts);
}

static int flashes(Light mode, uint32_t duration) {
  int count = 0;
  bool previous = false;
  for (uint32_t t = 0; t < duration; t += 10) {
    const bool lit = isLit(mode, t);
    if (lit && !previous) count++;
    previous = lit;
  }
  return count;
}

void test_lights() {
  for (uint32_t t = 0; t < 5000; t += 10) TEST_ASSERT_TRUE(isLit(Light::Connected, t));
  TEST_ASSERT_EQUAL(3, flashes(Light::Waiting, 6000));
  TEST_ASSERT_EQUAL(30, flashes(Light::Pairing, 6000));
  TEST_ASSERT_EQUAL(3, flashes(Light::Erased, ERASED_MS));
  TEST_ASSERT_FALSE(isLit(Light::Erased, ERASED_MS));
}

int main() {
  UNITY_BEGIN();
  RUN_TEST(test_short_press);
  RUN_TEST(test_bounce_is_ignored);
  RUN_TEST(test_hesitant_press_does_nothing);
  RUN_TEST(test_long_press_is_sent_once);
  RUN_TEST(test_clock_overflow);
  RUN_TEST(test_long_press_is_sent_before_release);
  RUN_TEST(test_two_presses);
  RUN_TEST(test_lights);
  return UNITY_END();
}
