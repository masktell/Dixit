#include "layouts.h"

#include <algorithm>
#include <cstddef>

namespace dixit {
namespace {

#include "layout_tables.inc"

struct Table {
  const LayoutEntry* entries;
  size_t count;
};

template <size_t N>
constexpr Table table(const LayoutEntry (&entries)[N]) {
  return {entries, N};
}

const Table TABLES[] = {table(LAYOUT_1), table(LAYOUT_2), table(LAYOUT_3), table(LAYOUT_4), table(LAYOUT_5)};
static_assert(sizeof(TABLES) / sizeof(TABLES[0]) == LAST_LAYOUT - FIRST_LAYOUT + 1, "une table par clavier");

}  // namespace

bool isKnownLayout(uint8_t layout) { return layout >= FIRST_LAYOUT && layout <= LAST_LAYOUT; }

const LayoutEntry* findCharacter(uint8_t layout, uint32_t character) {
  if (!isKnownLayout(layout)) return nullptr;
  const Table& t = TABLES[layout - FIRST_LAYOUT];
  // Les tables sont triées par caractère.
  const LayoutEntry* end = t.entries + t.count;
  const LayoutEntry* found = std::lower_bound(
      t.entries, end, character, [](const LayoutEntry& e, uint32_t c) { return e.character < c; });
  return found != end && found->character == character ? found : nullptr;
}

}  // namespace dixit
